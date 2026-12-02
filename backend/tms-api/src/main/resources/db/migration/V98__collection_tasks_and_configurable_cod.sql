-- ============================================================================
-- V98 - Collection tasks and configurable cash on delivery (ADR-046, amends ADR-041)
-- ============================================================================
-- Owner decision D2 (plan 2026-12, section 6b) and the cash-on-delivery defects E11-E16.
--
-- 1. Two company switches on tms.company_settings, both off by default:
--    cod_collect_on_failed_delivery - a collection may also be recorded when the order's delivery on
--      that trip FAILED (the customer pays although the goods were refused). The ceiling still holds,
--      and «Reeditar» (V95) carries only the unpaid balance to the redelivery order.
--    cod_collect_without_delivery - collection TASKS: a debt the customer owes without a delivery (an
--      earlier invoice), collected by the driver at a stop of a trip.
-- 2. tms.collection_task (planning module): what to collect, where, and on which trip. The office or
--    the ERP (integration API, idempotent on external source + reference) writes it; a carrier session
--    reads the tasks of its own visible trips and writes none. Its lifecycle column holds OPEN or
--    CANCELLED only: PARTIAL and COLLECTED are DERIVED from the ledger (tms.cod_collection), because
--    the driver who records the payment acts under carrier RLS and must not write the shipper's row.
-- 3. tms.cod_collection carries either an order or a task (exactly one): one ledger for reports,
--    corrections and the cash hand-over. Still append-only.
-- 4. tms.cod_handover: supplementary hand-overs (E11). A collection recorded after the trip's count was
--    confirmed is handed in with a further count (supplement_number 1, 2, ...), four eyes as before.
--    One live count per trip, currency and supplement; at most one PENDING per trip and currency.
-- 5. COD_TASK_COLLECT as a portal action, and the task it names on the receipt. The action list is
--    extended from its CURRENT definition (V96's technique) so a sibling migration's value is kept;
--    the V93 target rule is left untouched (its ELSE branch already demands order_id IS NULL) and a
--    separate constraint ties the task column to the new action.
-- 6. Integration scope integration.collection-task:write (the whole list, restated - V55 shape).
-- 7. Audit vocabulary: COLLECTION_TASK_ASSIGNED, COLLECTION_TASK_UNASSIGNED and the aggregate
--    COLLECTION_TASK, restated whole as every migration since V22 does (AuditVocabularyMigrationTest
--    reads the literal lists). NOTE for the release: V97 is written in parallel; if it restates either
--    list, V98's list must be the union of both.
--
-- Tenancy: p_tenant_company_scope on the new table (ADR-005). Carrier boundary: RESTRICTIVE
-- p_carrier_scope deferring to tms.trip (V57/V70/V93 pattern; V96 narrows it to the driver's trips).
-- No new user permission (ADR-041 section 6): tasks are read with settlement.invoice:read and written
-- with settlement.payment:record; the driver collects with portal.delivery:report.
--
-- Nothing is backfilled and no tenant data is touched.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. The company switches
-- ---------------------------------------------------------------------------
ALTER TABLE tms.company_settings
    ADD COLUMN cod_collect_on_failed_delivery boolean NOT NULL DEFAULT false,
    ADD COLUMN cod_collect_without_delivery boolean NOT NULL DEFAULT false;

COMMENT ON COLUMN tms.company_settings.cod_collect_on_failed_delivery IS
    'ADR-046: whether a cash-on-delivery collection may be recorded when the delivery on that trip FAILED '
    '(the customer pays although the goods were refused). Default off: only DELIVERED or PARTIAL.';
COMMENT ON COLUMN tms.company_settings.cod_collect_without_delivery IS
    'ADR-046: whether collection tasks (a debt collected at a stop without a delivery, e.g. an earlier '
    'invoice) may be created and collected. Default off.';

-- ---------------------------------------------------------------------------
-- 2. tms.collection_task
-- ---------------------------------------------------------------------------
CREATE TABLE tms.collection_task (
    id                       uuid          NOT NULL DEFAULT gen_random_uuid(),
    company_id               uuid          NOT NULL,
    -- Where the money is collected: the customer's location, the destination of a trip's stop.
    destination_id           uuid          NOT NULL,
    customer_name            text          NOT NULL,
    -- What is collected: INVOICE (factura), RECEIPT (boleta), DEBIT_NOTE, OTHER.
    document_type            text          NOT NULL,
    document_number          text          NOT NULL,
    currency                 text          NOT NULL,
    amount                   numeric(14,2) NOT NULL,
    -- CREDIT is not offered: a debt is not "collected" by leaving it on credit.
    accepted_methods         text[]        NOT NULL,
    -- The document's due date, informative.
    due_date                 date,
    -- The first operating day a trip may collect it (auto-assignment looks from this day on).
    collect_from             date          NOT NULL,
    notes                    text,
    -- OFFICE: typed in TMS. INTEGRATION: sent by the ERP (external_source + external_reference).
    source                   text          NOT NULL,
    external_source          text,
    external_reference       text,
    -- OPEN or CANCELLED. PARTIAL / COLLECTED are derived from tms.cod_collection (see the header).
    status                   text          NOT NULL DEFAULT 'OPEN',
    cancel_reason            text,
    cancelled_at             timestamptz,
    -- The trip (and its stop at destination_id) that collects it; null while unassigned.
    trip_id                  uuid,
    trip_stop_id             uuid,
    assignment_source        text,
    assigned_at              timestamptz,
    version                  bigint        NOT NULL DEFAULT 0,
    created_at               timestamptz   NOT NULL DEFAULT now(),
    updated_at               timestamptz   NOT NULL DEFAULT now(),
    -- Exactly one actor created it (the V31 rule): a person, or an integration credential.
    created_by               uuid,
    created_by_client        uuid,
    updated_by               uuid,
    updated_by_client        uuid,

    CONSTRAINT pk_collection_task PRIMARY KEY (id),
    CONSTRAINT uq_collection_task_id_company UNIQUE (id, company_id),
    CONSTRAINT fk_collection_task_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_collection_task_destination_company FOREIGN KEY (destination_id, company_id)
        REFERENCES tms.location (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_collection_task_trip_company FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_collection_task_stop_company FOREIGN KEY (trip_stop_id, company_id)
        REFERENCES tms.trip_stop (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_collection_task_created_by FOREIGN KEY (created_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_collection_task_updated_by FOREIGN KEY (updated_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_collection_task_created_by_client_company FOREIGN KEY (created_by_client, company_id)
        REFERENCES tms.integration_client (id, company_id),
    CONSTRAINT fk_collection_task_updated_by_client_company FOREIGN KEY (updated_by_client, company_id)
        REFERENCES tms.integration_client (id, company_id),

    CONSTRAINT ck_collection_task_customer_name CHECK (
        btrim(customer_name) <> '' AND char_length(customer_name) <= 200),
    CONSTRAINT ck_collection_task_document_type CHECK (
        document_type IN ('INVOICE', 'RECEIPT', 'DEBIT_NOTE', 'OTHER')),
    CONSTRAINT ck_collection_task_document_number CHECK (
        btrim(document_number) <> '' AND char_length(document_number) <= 60),
    CONSTRAINT ck_collection_task_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_collection_task_amount CHECK (amount > 0),
    CONSTRAINT ck_collection_task_methods CHECK (
        cardinality(accepted_methods) BETWEEN 1 AND 4
        AND accepted_methods <@ ARRAY['CASH', 'TRANSFER', 'YAPE_PLIN', 'CHECK']::text[]),
    CONSTRAINT ck_collection_task_notes CHECK (
        notes IS NULL OR (btrim(notes) <> '' AND char_length(notes) <= 500)),
    CONSTRAINT ck_collection_task_source CHECK (source IN ('OFFICE', 'INTEGRATION')),
    -- An integration task is keyed by the sender's reference; an office task may carry none.
    CONSTRAINT ck_collection_task_external CHECK (
        (external_source IS NULL) = (external_reference IS NULL)
        AND (source <> 'INTEGRATION' OR external_reference IS NOT NULL)
        AND (external_source IS NULL OR (btrim(external_source) <> '' AND char_length(external_source) <= 60))
        AND (external_reference IS NULL
             OR (btrim(external_reference) <> '' AND char_length(external_reference) <= 120))),
    CONSTRAINT ck_collection_task_status CHECK (status IN ('OPEN', 'CANCELLED')),
    CONSTRAINT ck_collection_task_cancelled CHECK (
        (status = 'CANCELLED') = (cancelled_at IS NOT NULL)
        AND (status = 'CANCELLED') = (cancel_reason IS NOT NULL)
        AND (cancel_reason IS NULL OR (btrim(cancel_reason) <> '' AND char_length(cancel_reason) <= 500))),
    -- A trip, its stop, how and when it was assigned: all or nothing.
    CONSTRAINT ck_collection_task_assignment CHECK (
        (trip_id IS NULL) = (trip_stop_id IS NULL)
        AND (trip_id IS NULL) = (assignment_source IS NULL)
        AND (trip_id IS NULL) = (assigned_at IS NULL)
        AND (assignment_source IS NULL OR assignment_source IN ('AUTO', 'OFFICE'))),
    CONSTRAINT ck_collection_task_created_actor CHECK (
        (created_by IS NOT NULL AND created_by_client IS NULL)
        OR (created_by IS NULL AND created_by_client IS NOT NULL)),
    CONSTRAINT ck_collection_task_updated_actor CHECK (updated_by IS NULL OR updated_by_client IS NULL)
);

CREATE UNIQUE INDEX uq_collection_task_external ON tms.collection_task
    (company_id, external_source, external_reference) WHERE external_reference IS NOT NULL;
CREATE INDEX ix_collection_task_trip ON tms.collection_task (company_id, trip_id) WHERE trip_id IS NOT NULL;
-- The auto-assignment scan: open tasks of a destination.
CREATE INDEX ix_collection_task_open_destination ON tms.collection_task (company_id, destination_id, collect_from)
    WHERE status = 'OPEN';

COMMENT ON TABLE tms.collection_task IS
    'A debt collected at a stop without a delivery (V98, ADR-046), e.g. an earlier invoice. A record; '
    'TMS moves no money (D-01). Its payments are rows of tms.cod_collection.';

ALTER TABLE tms.collection_task ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE ON tms.collection_task TO tms_app;
REVOKE DELETE ON tms.collection_task FROM tms_app;

CREATE POLICY p_tenant_company_scope ON tms.collection_task
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- A carrier (or driver) session reads the tasks of the trips it can see - tms.trip's carrier policy is
-- the predicate of the sub-select - and writes none. It may lock one (SELECT ... FOR UPDATE checks the
-- USING clause only) to serialise two payments of the same task.
CREATE POLICY p_carrier_scope ON tms.collection_task AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL
           OR (trip_id IS NOT NULL AND EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id)))
    WITH CHECK (tms.current_carrier_id() IS NULL);

-- ---------------------------------------------------------------------------
-- 3. tms.cod_collection: an order OR a task
-- ---------------------------------------------------------------------------
ALTER TABLE tms.cod_collection ALTER COLUMN order_id DROP NOT NULL;
ALTER TABLE tms.cod_collection ADD COLUMN collection_task_id uuid;
ALTER TABLE tms.cod_collection
    ADD CONSTRAINT fk_cod_collection_task_company FOREIGN KEY (collection_task_id, company_id)
        REFERENCES tms.collection_task (id, company_id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_cod_collection_subject CHECK ((order_id IS NULL) <> (collection_task_id IS NULL));

CREATE INDEX ix_cod_collection_task ON tms.cod_collection (company_id, collection_task_id)
    WHERE collection_task_id IS NOT NULL;

COMMENT ON COLUMN tms.cod_collection.collection_task_id IS
    'V98 (ADR-046): the collection task this payment settles; exactly one of order_id and collection_task_id.';

-- ---------------------------------------------------------------------------
-- 4. Supplementary hand-overs (E11)
-- ---------------------------------------------------------------------------
ALTER TABLE tms.cod_handover ADD COLUMN supplement_number integer NOT NULL DEFAULT 0;
ALTER TABLE tms.cod_handover ADD CONSTRAINT ck_cod_handover_supplement_number
    CHECK (supplement_number BETWEEN 0 AND 999);

COMMENT ON COLUMN tms.cod_handover.supplement_number IS
    'V98 (ADR-046, E11): 0 for the trip''s first count in a currency; n for the n-th supplementary count, '
    'which hands in what was collected after the earlier counts were confirmed.';

DROP INDEX tms.uq_cod_handover_live;
-- One live count per trip, currency and supplement; a rejected one leaves room for the recount.
CREATE UNIQUE INDEX uq_cod_handover_live ON tms.cod_handover (company_id, trip_id, currency, supplement_number)
    WHERE status IN ('PENDING', 'CONFIRMED');
-- And never two counts waiting at once for the same trip and currency.
CREATE UNIQUE INDEX uq_cod_handover_pending ON tms.cod_handover (company_id, trip_id, currency)
    WHERE status = 'PENDING';

-- ---------------------------------------------------------------------------
-- 5. COD_TASK_COLLECT as a portal action
-- ---------------------------------------------------------------------------
DO $$
DECLARE
    definition text;
BEGIN
    SELECT pg_get_constraintdef(oid) INTO definition
      FROM pg_constraint
     WHERE conname = 'ck_portal_action_receipt_action' AND conrelid = 'tms.portal_action_receipt'::regclass;
    IF position('''COD_TASK_COLLECT''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''COD_TASK_COLLECT''::text, ');
        EXECUTE 'ALTER TABLE tms.portal_action_receipt DROP CONSTRAINT ck_portal_action_receipt_action';
        EXECUTE 'ALTER TABLE tms.portal_action_receipt ADD CONSTRAINT ck_portal_action_receipt_action ' || definition;
    END IF;
END
$$;

ALTER TABLE tms.portal_action_receipt ADD COLUMN collection_task_id uuid;
ALTER TABLE tms.portal_action_receipt
    ADD CONSTRAINT fk_portal_action_receipt_task_company FOREIGN KEY (collection_task_id, company_id)
        REFERENCES tms.collection_task (id, company_id) ON DELETE RESTRICT,
    -- A task payment names its stop and its task; no other action names a task.
    ADD CONSTRAINT ck_portal_action_receipt_task_target CHECK (
        (action = 'COD_TASK_COLLECT') = (collection_task_id IS NOT NULL)
        AND (action <> 'COD_TASK_COLLECT' OR trip_stop_id IS NOT NULL));

-- ---------------------------------------------------------------------------
-- 6. Integration scopes (V55 shape: the whole list, restated)
-- ---------------------------------------------------------------------------
ALTER TABLE tms.integration_client_scope DROP CONSTRAINT ck_integration_client_scope_value;
ALTER TABLE tms.integration_client_scope ADD CONSTRAINT ck_integration_client_scope_value CHECK (
    scope IN ('integration.location:write', 'integration.order:write', 'integration.shipment:read',
              'integration.tracking:write', 'integration.tender:respond',
              'integration.dispatch:write', 'integration.warehouse-milestone:write',
              'integration.document:write',
              -- V59 (ADR-022).
              'integration.material:write',
              -- V61 (ADR-025 section 4).
              'integration.order:read', 'integration.warehouse-order-event:write',
              -- V67 (ADR-023 section 2).
              'integration.payable-payment:write',
              -- V98 (ADR-046).
              'integration.collection-task:write'));

-- ---------------------------------------------------------------------------
-- 7. Audit vocabulary
-- ---------------------------------------------------------------------------
ALTER TABLE tms.audit_event DROP CONSTRAINT ck_audit_event_action;
ALTER TABLE tms.audit_event ADD CONSTRAINT ck_audit_event_action CHECK (action IN (
    'CREATE',
    'UPDATE',
    'ACTIVATE',
    'DEACTIVATE',
    'ASSIGN_ORDER',
    'REMOVE_ORDER',
    'MOVE_ORDER',
    'VEHICLE_CHANGE',
    'DRIVER_CHANGE',
    'CONFIRM',
    'CANCEL',
    'CREDENTIAL_CREATE',
    'CREDENTIAL_ROTATE',
    'CREDENTIAL_REVOKE',
    'AUTO_PLAN',
    'IMPORT_EXECUTED',
    'SHIPMENT_CONFIRMED',
    'SHIPMENT_READY',
    'SHIPMENT_DISPATCHED',
    'SHIPMENT_COMPLETED',
    'SHIPMENT_CANCELLED',
    'DELIVERY_RESULT_RECORDED',
    'COST_ESTIMATED',
    'COST_ACTUAL_RECORDED',
    'COST_CLOSED',
    'COST_REOPENED',
    'TENDER_SENT',
    'TENDER_ACCEPTED',
    'TENDER_REJECTED',
    'TENDER_EXPIRED',
    'TENDER_CANCELLED',
    'ROLES_CHANGED',
    'ORDER_REOPENED',
    'WATERFALL_STARTED',
    'WATERFALL_ENDED',
    'APPOINTMENT_BOOKED',
    'APPOINTMENT_RESCHEDULED',
    'APPOINTMENT_CANCELLED',
    'APPOINTMENT_NO_SHOW',
    'RESOURCE_BLOCKED',
    'RESOURCE_RELEASED',
    'INVOICE_RECEIVED',
    'INVOICE_MATCHED',
    'INVOICE_APPROVED',
    'INVOICE_REJECTED',
    'INVOICE_EXPORTED',
    'DISPATCH_OVERRIDDEN',
    'ORDER_RELEASED',
    'ORDER_HOLD_PLACED',
    'ORDER_HOLD_RELEASED',
    'MATERIAL_PROFILE_CREATED',
    'MATERIAL_PROFILE_UPDATED',
    'TOLERANCE_POLICY_CHANGED',
    'ACCRUAL_CREATED',
    'ACCRUAL_ADJUSTED',
    'ACCRUAL_CONSUMED',
    'ACCRUAL_REVERSED',
    'ACCRUAL_JOURNAL_EXPORTED',
    'GL_MAPPING_CHANGED',
    'CREDIT_NOTE_RECEIVED',
    'DEBIT_NOTE_RECEIVED',
    'PENALTY_ACCEPTED',
    'RETENTION_OVERRIDDEN',
    'PAYABLE_SCHEDULED',
    'PAYABLE_HOLD_PLACED',
    'PAYABLE_HOLD_RELEASED',
    'PAYMENT_REQUESTED',
    'PAYMENT_REQUEST_REJECTED',
    'PAYMENT_RECORDED',
    'COST_ALLOCATED',
    'CLAIM_OPENED',
    'CLAIM_UPDATED',
    'CLAIM_SUBMITTED',
    'CLAIM_ACCEPTED',
    'CLAIM_PARTIALLY_ACCEPTED',
    'CLAIM_REJECTED',
    'CLAIM_CLOSED',
    'CLAIM_CANCELLED',
    'CLAIM_EVIDENCE_ADDED',
    'TRACKING_LINK_CREATED',
    'TRACKING_LINK_REVOKED',
    'COD_EXPECTATION_SET',
    'COD_EXPECTATION_REMOVED',
    'COD_COLLECTED',
    'COD_ADJUSTED',
    'COD_HANDOVER_RECORDED',
    'COD_HANDOVER_CONFIRMED',
    'COD_HANDOVER_REJECTED',
    'ORDER_RESCHEDULED',
    'ORDER_REDELIVERY_CREATED',
    'COLLECTION_TASK_ASSIGNED',
    'COLLECTION_TASK_UNASSIGNED'
));

ALTER TABLE tms.audit_event DROP CONSTRAINT ck_audit_event_aggregate_type;
ALTER TABLE tms.audit_event ADD CONSTRAINT ck_audit_event_aggregate_type CHECK (aggregate_type IN (
    'APPOINTMENT',
    'APP_USER',
    'CARRIER',
    'CARRIER_INVOICE',
    'COMPANY',
    'DRIVER',
    'FREIGHT_ACCRUAL',
    'FREIGHT_CLAIM',
    'GL_ACCOUNT_MAPPING',
    'INTEGRATION_CLIENT',
    'LOCATION',
    'LOCATION_RESOURCE',
    'MASTER_DATA_IMPORT_BATCH',
    'MATERIAL_PROFILE',
    'MEMBERSHIP',
    'ORDER_IMPORT_BATCH',
    'OWN_FLEET_COST_PROFILE',
    'PLANNING_RUN',
    'RATE_CARD',
    'SHIPMENT',
    'TOLERANCE_POLICY',
    'TRANSPORT_ORDER',
    'TRIP',
    'TRIP_COST',
    'VEHICLE',
    'WEBHOOK_SUBSCRIPTION',
    'FLEET_DOCUMENT',
    'FLEET_DOCUMENT_POLICY',
    'GPS_PROVIDER_CONNECTION',
    'COD_HANDOVER',
    'COLLECTION_TASK'
));
