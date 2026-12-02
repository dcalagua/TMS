-- ============================================================================
-- V96 - Driver identity and driver-started trips (ADR-044)
-- ============================================================================
-- Amends ADR-013 (a fourth dispatch source, DRIVER), ADR-018 (visibility and roles) and ADR-039
-- (push recipients).
--
-- 1. Driver identity. tms.membership.driver_id links a carrier membership to ONE fleet driver of that
--    carrier (composite FK: the driver belongs to the membership's carrier and company). A driver is
--    linked to at most one active membership. A new role level DRIVER and the role CARRIER_DRIVER: a
--    driver membership grants DRIVER roles only, an operator membership (carrier, no driver) CARRIER
--    roles only (JdbcIdentityRepository). CARRIER_DRIVER holds the portal's execution permissions and
--    NOT portal.invoice:read.
-- 2. tms.current_driver_id() and the trip's carrier policy narrowed: a driver transaction sees only the
--    trips assigned to its driver. Every V57/V70/V81/V82/V88/V93 child policy defers to tms.trip (an
--    EXISTS on the trip, which is itself filtered), so narrowing the trip narrows all of them.
-- 3. The driver starts the trip: company_settings.driver_can_start_trip (default true),
--    trip.start_odometer_km, dispatch source DRIVER (a person: dispatched_by), portal action TRIP_START.
-- 4. driver_push: a carrier session may queue a push for one of its own visible trips (the driver who
--    starts a trip publishes the same facts the office does), and see those rows; never update one.
-- 5. Backfill: document delivery rows for trips that became visible under the new rule (CONFIRMED,
--    READY_FOR_DISPATCH, IN_TRANSIT without a warehouse dispatch). COMPLETED history is not backfilled.
--
-- Catalogue CHECKs are extended from their CURRENT definition (pg_get_constraintdef, V82's technique),
-- so a value a sibling migration of the same release adds is kept.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. Driver identity on the membership
-- ---------------------------------------------------------------------------
-- Target of the membership's composite FK: (driver, its carrier, its company).
ALTER TABLE tms.driver ADD CONSTRAINT uq_driver_id_carrier_company UNIQUE (id, carrier_id, company_id);

ALTER TABLE tms.membership ADD COLUMN driver_id uuid;

-- MATCH SIMPLE: no driver, no check. With a driver, the driver must belong to the membership's carrier
-- and company. A driver moved to another carrier while linked is refused (RESTRICT): unlink it first.
ALTER TABLE tms.membership ADD CONSTRAINT fk_membership_driver_carrier_company
    FOREIGN KEY (driver_id, carrier_id, company_id) REFERENCES tms.driver (id, carrier_id, company_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT;
-- A driver membership is a carrier membership (which V57 already makes company-scoped).
ALTER TABLE tms.membership ADD CONSTRAINT ck_membership_driver_requires_carrier
    CHECK (driver_id IS NULL OR carrier_id IS NOT NULL);
-- One fleet driver, one active app user: a push and a "my trips" list must name one person.
CREATE UNIQUE INDEX ux_membership_driver_active ON tms.membership (driver_id)
    WHERE driver_id IS NOT NULL AND active;

COMMENT ON COLUMN tms.membership.driver_id IS
    'ADR-044: set (only on a carrier membership), the membership is that fleet driver''s app login: it holds '
    'DRIVER roles only and sees only the trips assigned to that driver (Java and tms.current_driver_id()). '
    'Null: a carrier operator (all the carrier''s trips) or an ordinary membership.';

-- The role level: DRIVER roles for a driver membership and nothing else.
DO $$
DECLARE
    definition text;
BEGIN
    SELECT pg_get_constraintdef(oid) INTO definition
      FROM pg_constraint
     WHERE conname = 'ck_role_scope_level' AND conrelid = 'tms.role'::regclass;
    IF position('''DRIVER''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''DRIVER''::text, ');
        EXECUTE 'ALTER TABLE tms.role DROP CONSTRAINT ck_role_scope_level';
        EXECUTE 'ALTER TABLE tms.role ADD CONSTRAINT ck_role_scope_level ' || definition;
    END IF;
END
$$;

INSERT INTO tms.role (code, name, description, scope_level, system_managed) VALUES
    ('CARRIER_DRIVER', 'Carrier driver',
     'One fleet driver of a carrier: sees only the trips assigned to that driver, executes them from the '
     'portal or the driver app (start, stops, deliveries, documents, chat, position). Reads no invoices.',
     'DRIVER', true);

INSERT INTO tms.role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM tms.role r
CROSS JOIN tms.permission p
WHERE r.code = 'CARRIER_DRIVER'
  AND p.code IN ('portal.trip:read', 'portal.document:report', 'portal.stop:execute', 'portal.delivery:report');

-- ---------------------------------------------------------------------------
-- 2. The driver boundary in Row Level Security
-- ---------------------------------------------------------------------------
CREATE FUNCTION tms.current_driver_id() RETURNS uuid
    LANGUAGE sql
    STABLE
    SET search_path = pg_catalog, pg_temp
AS $$
    SELECT NULLIF(current_setting('tms.driver_id', true), '')::uuid
$$;

COMMENT ON FUNCTION tms.current_driver_id() IS
    'The fleet driver a driver-app transaction acts for, published by the backend beside tms.carrier_id '
    '(ADR-044). NULL for every other transaction - a carrier operator included - which the policy allows.';

REVOKE ALL ON FUNCTION tms.current_driver_id() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION tms.current_driver_id() TO tms_app;

-- The trip's carrier policy, narrowed for a driver. Its children defer to it through EXISTS.
DROP POLICY p_carrier_scope ON tms.trip;
CREATE POLICY p_carrier_scope ON tms.trip AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL
           OR (carrier_id = tms.current_carrier_id()
               AND (tms.current_driver_id() IS NULL OR driver_id = tms.current_driver_id())))
    WITH CHECK (tms.current_carrier_id() IS NULL
           OR (carrier_id = tms.current_carrier_id()
               AND (tms.current_driver_id() IS NULL OR driver_id = tms.current_driver_id())));

-- ---------------------------------------------------------------------------
-- 3. The driver starts the trip
-- ---------------------------------------------------------------------------
ALTER TABLE tms.company_settings
    ADD COLUMN driver_can_start_trip boolean NOT NULL DEFAULT true;

COMMENT ON COLUMN tms.company_settings.driver_can_start_trip IS
    'ADR-044: whether the driver may start (dispatch) a trip from the portal or the app. Only in the '
    'MANUAL and HYBRID dispatch modes; EXTERNAL_REQUIRED always waits for the warehouse/ERP.';

ALTER TABLE tms.trip ADD COLUMN start_odometer_km numeric(10, 1);
ALTER TABLE tms.trip ADD CONSTRAINT ck_trip_start_odometer_km
    CHECK (start_odometer_km IS NULL OR (start_odometer_km >= 0 AND start_odometer_km <= 9999999));

COMMENT ON COLUMN tms.trip.start_odometer_km IS
    'ADR-044: the odometer the driver read when starting the trip, as typed. Informative; null when not given.';

DO $$
DECLARE
    definition text;
BEGIN
    SELECT pg_get_constraintdef(oid) INTO definition
      FROM pg_constraint
     WHERE conname = 'ck_trip_dispatch_source' AND conrelid = 'tms.trip'::regclass;
    IF position('''DRIVER''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''DRIVER''::text, ');
        EXECUTE 'ALTER TABLE tms.trip DROP CONSTRAINT ck_trip_dispatch_source';
        EXECUTE 'ALTER TABLE tms.trip ADD CONSTRAINT ck_trip_dispatch_source ' || definition;
    END IF;

    SELECT pg_get_constraintdef(oid) INTO definition
      FROM pg_constraint
     WHERE conname = 'ck_portal_action_receipt_action' AND conrelid = 'tms.portal_action_receipt'::regclass;
    IF position('''TRIP_START''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''TRIP_START''::text, ');
        EXECUTE 'ALTER TABLE tms.portal_action_receipt DROP CONSTRAINT ck_portal_action_receipt_action';
        EXECUTE 'ALTER TABLE tms.portal_action_receipt ADD CONSTRAINT ck_portal_action_receipt_action ' || definition;
    END IF;
END
$$;

-- A driver's start names the person, like an operator's dispatch.
ALTER TABLE tms.trip DROP CONSTRAINT ck_trip_dispatch_actor;
ALTER TABLE tms.trip ADD CONSTRAINT ck_trip_dispatch_actor CHECK (
    CASE dispatch_source
        WHEN 'OPERATOR'          THEN dispatched_by IS NOT NULL AND dispatched_by_client IS NULL
        WHEN 'OPERATOR_OVERRIDE' THEN dispatched_by IS NOT NULL AND dispatched_by_client IS NULL
        WHEN 'DRIVER'            THEN dispatched_by IS NOT NULL AND dispatched_by_client IS NULL
        WHEN 'INTEGRATION'       THEN dispatched_by IS NULL     AND dispatched_by_client IS NOT NULL
        ELSE dispatched_by IS NULL AND dispatched_by_client IS NULL
    END);

COMMENT ON COLUMN tms.trip.dispatch_source IS
    'How the trip departed (ADR-013, ADR-044): OPERATOR (a person in the office), OPERATOR_OVERRIDE (a person '
    'overriding EXTERNAL_REQUIRED, with a reason), DRIVER (the driver started it from the portal or the app; '
    'dispatched_by is that app user) or INTEGRATION (a warehouse/ERP dispatch document, credential in '
    'dispatched_by_client). Null until the trip departs. Names no product.';

-- ---------------------------------------------------------------------------
-- 4. driver_push: a carrier session may queue its own trips' pushes, never update or retry one
-- ---------------------------------------------------------------------------
-- INSERT ... ON CONFLICT DO NOTHING (DriverPushOutbox) applies the SELECT policy to the proposed row, so
-- the carrier session may also see its own carrier's rows of the trips it can see (tms.trip's policy is
-- the predicate of the sub-select: a driver, only its own trips). Nothing there is beyond what the portal
-- already shows - a shipment number and a Spanish sentence.
DROP POLICY p_carrier_scope ON tms.driver_push;
CREATE POLICY p_carrier_scope_select ON tms.driver_push AS RESTRICTIVE
    FOR SELECT TO tms_app
    USING (tms.current_carrier_id() IS NULL
           OR (carrier_id = tms.current_carrier_id()
               AND EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id)));
CREATE POLICY p_carrier_scope_update ON tms.driver_push AS RESTRICTIVE
    FOR UPDATE TO tms_app USING (tms.current_carrier_id() IS NULL) WITH CHECK (tms.current_carrier_id() IS NULL);
CREATE POLICY p_carrier_scope_insert ON tms.driver_push AS RESTRICTIVE
    FOR INSERT TO tms_app
    WITH CHECK (tms.current_carrier_id() IS NULL
                OR (carrier_id = tms.current_carrier_id()
                    AND EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id)));

-- ---------------------------------------------------------------------------
-- 5. Backfill: trips visible under the new rule that no warehouse dispatch materialised
-- ---------------------------------------------------------------------------
-- Flyway runs as the schema owner, so RLS does not apply here.
INSERT INTO tms.document_delivery (company_id, trip_id, document_id, document_type, document_number)
SELECT DISTINCT t.company_id, t.id, d.id, d.document_type, d.document_number
FROM tms.trip t
JOIN tms.trip_order_assignment a
  ON a.trip_id = t.id AND a.company_id = t.company_id AND a.status = 'ACTIVE'
JOIN tms.logistics_document_order lo
  ON lo.order_id = a.order_id AND lo.company_id = t.company_id
JOIN tms.logistics_document d
  ON d.id = lo.document_id AND d.company_id = t.company_id
WHERE t.status IN ('CONFIRMED', 'READY_FOR_DISPATCH', 'IN_TRANSIT')
  AND t.carrier_id IS NOT NULL
ON CONFLICT (trip_id, document_id) DO NOTHING;

INSERT INTO tms.document_delivery_order (document_delivery_id, order_id, company_id)
SELECT DISTINCT dd.id, a.order_id, dd.company_id
FROM tms.document_delivery dd
JOIN tms.trip t ON t.id = dd.trip_id AND t.company_id = dd.company_id
JOIN tms.trip_order_assignment a
  ON a.trip_id = dd.trip_id AND a.company_id = dd.company_id AND a.status = 'ACTIVE'
JOIN tms.logistics_document_order lo
  ON lo.order_id = a.order_id AND lo.document_id = dd.document_id AND lo.company_id = dd.company_id
WHERE t.status IN ('CONFIRMED', 'READY_FOR_DISPATCH', 'IN_TRANSIT')
ON CONFLICT DO NOTHING;
