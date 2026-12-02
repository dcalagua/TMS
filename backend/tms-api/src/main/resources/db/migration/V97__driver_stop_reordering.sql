-- ============================================================================
-- V97 - The driver reorders their pending stops, and sees the route on a map (ADR-045)
-- ============================================================================
-- Amends ADR-034 ("nothing resequences a trip by itself" - the driver is a person, not a job) and
-- ADR-037 (the office re-optimises a trip on the road; now the driver may reorder it too).
--
-- 1. tms.company_settings.driver_stop_reorder: FREE (default; the driver's order is applied at once),
--    APPROVAL (the driver proposes, the office approves or rejects) or DISABLED.
-- 2. tms.trip.sequence_source gains DRIVER: the stop order was chosen by the trip's driver - applied at
--    once (FREE) or approved by the office (APPROVAL; the approver is the row's updated_by and the
--    proposal's decided_by).
-- 3. tms.portal_action_receipt gains STOP_REORDER: «Guardar orden» / «Enviar propuesta» carries an
--    Idempotency-Key like every portal write (ADR-018 section 5).
-- 4. tms.stop_sequence_proposal: the driver's proposals in APPROVAL mode. One PENDING per trip (a newer
--    proposal supersedes it). Tenant policy (ADR-005) and the carrier/driver scope of V57/V96: the row
--    defers to its trip through EXISTS, and tms.trip's own policy already narrows a driver to their trips.
--
-- Catalogue CHECKs are extended from their CURRENT definition (pg_get_constraintdef, V82's and V96's
-- technique), so a value a sibling migration of the same release adds is kept.
-- No permission is added: the driver reorders under portal.stop:execute, the office reads proposals
-- under planning.trip:read and decides under planning.trip:manage.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. The company setting
-- ---------------------------------------------------------------------------
ALTER TABLE tms.company_settings
    ADD COLUMN driver_stop_reorder text NOT NULL DEFAULT 'FREE';

ALTER TABLE tms.company_settings ADD CONSTRAINT ck_company_settings_driver_stop_reorder
    CHECK (driver_stop_reorder IN ('FREE', 'APPROVAL', 'DISABLED'));

COMMENT ON COLUMN tms.company_settings.driver_stop_reorder IS
    'ADR-045: may the driver reorder the pending stops of a trip on the road? FREE (default: applied at once, '
    'sequence_source DRIVER), APPROVAL (a proposal the office approves or rejects) or DISABLED.';

-- ---------------------------------------------------------------------------
-- 2. and 3. The catalogues
-- ---------------------------------------------------------------------------
DO $$
DECLARE
    definition text;
BEGIN
    SELECT pg_get_constraintdef(oid) INTO definition
      FROM pg_constraint
     WHERE conname = 'ck_trip_sequence_source' AND conrelid = 'tms.trip'::regclass;
    IF position('''DRIVER''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''DRIVER''::text, ');
        EXECUTE 'ALTER TABLE tms.trip DROP CONSTRAINT ck_trip_sequence_source';
        EXECUTE 'ALTER TABLE tms.trip ADD CONSTRAINT ck_trip_sequence_source ' || definition;
    END IF;

    SELECT pg_get_constraintdef(oid) INTO definition
      FROM pg_constraint
     WHERE conname = 'ck_portal_action_receipt_action' AND conrelid = 'tms.portal_action_receipt'::regclass;
    IF position('''STOP_REORDER''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''STOP_REORDER''::text, ');
        EXECUTE 'ALTER TABLE tms.portal_action_receipt DROP CONSTRAINT ck_portal_action_receipt_action';
        EXECUTE 'ALTER TABLE tms.portal_action_receipt ADD CONSTRAINT ck_portal_action_receipt_action ' || definition;
    END IF;
END
$$;

COMMENT ON COLUMN tms.trip.sequence_source IS
    'Who chose the current stop order (V78, ADR-034, ADR-045): OPTIMIZED (an optimiser proposal a planner '
    'applied), MANUAL (the route editor) or DRIVER (the trip''s driver, on the road - applied at once or '
    'approved by the office). NULL while the stops are still in assignment order.';

-- ---------------------------------------------------------------------------
-- 4. tms.stop_sequence_proposal
-- ---------------------------------------------------------------------------
CREATE TABLE tms.stop_sequence_proposal (
    id                        uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id                uuid        NOT NULL,
    trip_id                   uuid        NOT NULL,
    -- The trip version the driver measured the proposal on; informative (approval re-validates the
    -- pending set, not the version, because stop execution moves on while the office reads).
    trip_version              bigint      NOT NULL,
    -- The trip's PENDING stops in the order the driver proposes; the resolved ones never move.
    stop_ids                  uuid[]      NOT NULL,
    status                    text        NOT NULL DEFAULT 'PENDING',
    proposed_by               uuid        NOT NULL,
    -- The preview the driver saw, so the office compares the same figures (routing port, ADR-010).
    distance_km_before        numeric(12,3),
    distance_km_after         numeric(12,3),
    window_violations_before  integer,
    window_violations_after   integer,
    decided_by                uuid,
    decided_at                timestamptz,
    decision_reason           text,
    created_at                timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_stop_sequence_proposal PRIMARY KEY (id),
    CONSTRAINT fk_stop_sequence_proposal_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_stop_sequence_proposal_trip_company FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_stop_sequence_proposal_proposed_by FOREIGN KEY (proposed_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_stop_sequence_proposal_decided_by FOREIGN KEY (decided_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_stop_sequence_proposal_status
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'SUPERSEDED')),
    CONSTRAINT ck_stop_sequence_proposal_stops CHECK (cardinality(stop_ids) BETWEEN 1 AND 500),
    CONSTRAINT ck_stop_sequence_proposal_version CHECK (trip_version >= 0),
    -- A pending proposal is undecided; a closed one says when. APPROVED and REJECTED name a person,
    -- SUPERSEDED is the driver's own newer proposal and names nobody.
    CONSTRAINT ck_stop_sequence_proposal_decision CHECK (
        CASE status
            WHEN 'PENDING'    THEN decided_at IS NULL AND decided_by IS NULL AND decision_reason IS NULL
            WHEN 'APPROVED'   THEN decided_at IS NOT NULL AND decided_by IS NOT NULL
            WHEN 'REJECTED'   THEN decided_at IS NOT NULL AND decided_by IS NOT NULL
                                   AND decision_reason IS NOT NULL
            ELSE decided_at IS NOT NULL
        END),
    CONSTRAINT ck_stop_sequence_proposal_reason_length
        CHECK (decision_reason IS NULL OR (btrim(decision_reason) <> '' AND char_length(decision_reason) <= 500)),
    CONSTRAINT ck_stop_sequence_proposal_figures CHECK (
        (distance_km_before IS NULL OR distance_km_before >= 0)
        AND (distance_km_after IS NULL OR distance_km_after >= 0)
        AND (window_violations_before IS NULL OR window_violations_before >= 0)
        AND (window_violations_after IS NULL OR window_violations_after >= 0))
);

-- One open proposal per trip: the driver's newer one supersedes it in the same transaction.
CREATE UNIQUE INDEX ux_stop_sequence_proposal_pending ON tms.stop_sequence_proposal (trip_id)
    WHERE status = 'PENDING';
CREATE INDEX ix_stop_sequence_proposal_trip ON tms.stop_sequence_proposal (company_id, trip_id, created_at DESC);

COMMENT ON TABLE tms.stop_sequence_proposal IS
    'ADR-045: a driver''s proposed order for the pending stops of a trip on the road, in a company whose '
    'driver_stop_reorder is APPROVAL. The office approves (applied as sequence_source DRIVER) or rejects '
    'with a reason. Never deleted.';

ALTER TABLE tms.stop_sequence_proposal ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT ON tms.stop_sequence_proposal TO tms_app;
REVOKE UPDATE, DELETE ON tms.stop_sequence_proposal FROM tms_app;
-- Only the decision changes; what was proposed never does.
GRANT UPDATE (status, decided_by, decided_at, decision_reason) ON tms.stop_sequence_proposal TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.stop_sequence_proposal
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- The carrier (and, since V96, the driver) boundary: the trip's own policy is the predicate.
CREATE POLICY p_carrier_scope ON tms.stop_sequence_proposal AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id))
    WITH CHECK (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id));
