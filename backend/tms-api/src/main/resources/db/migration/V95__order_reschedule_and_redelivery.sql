-- ============================================================================
-- V95 - Rescheduling an order, and a redelivery order for a failed one (ADR-043)
-- ============================================================================
-- Two capabilities after an order has met the plan:
--
-- 1. «Reprogramar». An order in the pool, or on a trip that has not left, gets a new service date and
--    a reason; if it was on a trip it comes off that trip in the same transaction. The order keeps
--    its status (or returns to READY_FOR_PLANNING from PLANNED): a new date is not a content edit.
--    tms.order_reschedule is the history - append-only, one row per date change, with the trip it
--    was taken off when there was one. "Reprogramado (n)" is derived from it; no new OrderStatus.
--
-- 2. «Reeditar». An order closed out DELIVERY_FAILED or PARTIALLY_DELIVERED may be followed by a NEW
--    order - "<root>-R<n>" - carrying only what is still owed. The original keeps its true status;
--    the child points back at it (redelivery_of_order_id), at the first order of the chain
--    (root_order_id) and carries its attempt number. At most one non-cancelled child per order
--    (uq_transport_order_open_redelivery). Whether the old «Reabrir» remains available is per
--    company: tms.company_settings.redelivery_mode, REOPEN (default, today's behaviour) or
--    REDELIVERY_ORDER.
--
-- 3. ORDER_REDELIVERY_CREATED in the business outbox and the webhook vocabulary (resource "order",
--    reference = the new order's number; the receiver reads the order, which names its original).
-- 4. Audit vocabulary: ORDER_RESCHEDULED and ORDER_REDELIVERY_CREATED, restated whole as every
--    migration since V22 does (AuditVocabularyMigrationTest reads the literal list).
--
-- Tenancy: p_tenant_company_scope on the new table (ADR-005); a carrier session sees none of it.
-- No new permission: rescheduling is orders.order:manage (plus planning.trip:manage when the order
-- comes off a trip), a redelivery is orders.order:manage, the mode is iam.company:manage.
--
-- Nothing is backfilled and no tenant data is touched.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. tms.order_reschedule
-- ---------------------------------------------------------------------------
CREATE TABLE tms.order_reschedule (
    id                        uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id                uuid        NOT NULL,
    order_id                  uuid        NOT NULL,
    from_service_date         date        NOT NULL,
    to_service_date           date        NOT NULL,
    reason_code               text        NOT NULL,
    note                      text,
    -- The trip the order was taken off by this reschedule, when it was on one that had not left.
    released_trip_id          uuid,
    -- Its shipment number(s) at that moment, so the history reads the same after the trip is gone.
    released_shipment_number  text,
    created_at                timestamptz NOT NULL DEFAULT now(),
    -- Exactly one actor (the V31 rule): a person, or an integration credential.
    created_by                uuid,
    created_by_client         uuid,

    CONSTRAINT pk_order_reschedule PRIMARY KEY (id),
    CONSTRAINT uq_order_reschedule_id_company UNIQUE (id, company_id),
    CONSTRAINT fk_order_reschedule_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_reschedule_order_company FOREIGN KEY (order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_reschedule_trip_company FOREIGN KEY (released_trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_reschedule_created_by FOREIGN KEY (created_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_reschedule_created_by_client FOREIGN KEY (created_by_client)
        REFERENCES tms.integration_client (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_reschedule_created_by_client_company FOREIGN KEY (created_by_client, company_id)
        REFERENCES tms.integration_client (id, company_id),

    CONSTRAINT ck_order_reschedule_reason_code CHECK (reason_code IN (
        'CUSTOMER_REQUEST', 'CUSTOMER_ABSENT', 'NO_STOCK', 'ADDRESS_ISSUE', 'NO_CAPACITY', 'CREDIT_HOLD',
        'WEATHER_OR_ROAD', 'OTHER')),
    CONSTRAINT ck_order_reschedule_dates CHECK (to_service_date <> from_service_date),
    CONSTRAINT ck_order_reschedule_note CHECK (
        note IS NULL OR (btrim(note) <> '' AND char_length(note) <= 500)),
    -- OTHER says nothing by itself: the person says what.
    CONSTRAINT ck_order_reschedule_other_needs_note CHECK (reason_code <> 'OTHER' OR note IS NOT NULL),
    CONSTRAINT ck_order_reschedule_shipment CHECK (
        released_shipment_number IS NULL
        OR (btrim(released_shipment_number) <> '' AND char_length(released_shipment_number) <= 500)),
    CONSTRAINT ck_order_reschedule_actor CHECK (
        (created_by IS NOT NULL AND created_by_client IS NULL)
        OR (created_by IS NULL AND created_by_client IS NOT NULL))
);

CREATE INDEX ix_order_reschedule_order ON tms.order_reschedule (company_id, order_id, created_at DESC);
CREATE INDEX ix_order_reschedule_trip ON tms.order_reschedule (released_trip_id)
    WHERE released_trip_id IS NOT NULL;

COMMENT ON TABLE tms.order_reschedule IS
    'Every service-date change of an order made through «Reprogramar» (V95, ADR-043): from, to, the '
    'reason and the trip it was taken off. Append-only; "Reprogramado (n)" is derived from it.';

ALTER TABLE tms.order_reschedule ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT ON tms.order_reschedule TO tms_app;
REVOKE UPDATE, DELETE ON tms.order_reschedule FROM tms_app;

CREATE POLICY p_tenant_company_scope ON tms.order_reschedule
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- A carrier-portal transaction sees none of the shipper's rescheduling history.
CREATE POLICY p_carrier_scope ON tms.order_reschedule AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);

-- ---------------------------------------------------------------------------
-- 2. The redelivery chain on tms.transport_order
-- ---------------------------------------------------------------------------
ALTER TABLE tms.transport_order
    ADD COLUMN redelivery_of_order_id  uuid,
    ADD COLUMN root_order_id           uuid,
    ADD COLUMN redelivery_attempt      integer,
    ADD COLUMN redelivery_reason_code  text,
    ADD COLUMN redelivery_note         text;

ALTER TABLE tms.transport_order
    -- Composite, so a redelivery can never point at another company's order (ADR-003).
    ADD CONSTRAINT fk_transport_order_redelivery_of FOREIGN KEY (redelivery_of_order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_transport_order_root_order FOREIGN KEY (root_order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    -- A redelivery names its parent, its root, its attempt and its reason; an ordinary order none.
    ADD CONSTRAINT ck_transport_order_redelivery_lineage CHECK (
        (redelivery_of_order_id IS NULL) = (root_order_id IS NULL)
        AND (redelivery_of_order_id IS NULL) = (redelivery_attempt IS NULL)
        AND (redelivery_of_order_id IS NULL) = (redelivery_reason_code IS NULL)
        AND (redelivery_of_order_id IS NOT NULL OR redelivery_note IS NULL)),
    ADD CONSTRAINT ck_transport_order_redelivery_not_self CHECK (
        (redelivery_of_order_id IS NULL OR redelivery_of_order_id <> id)
        AND (root_order_id IS NULL OR root_order_id <> id)),
    ADD CONSTRAINT ck_transport_order_redelivery_attempt CHECK (
        redelivery_attempt IS NULL OR redelivery_attempt BETWEEN 1 AND 99),
    ADD CONSTRAINT ck_transport_order_redelivery_reason_code CHECK (redelivery_reason_code IN (
        'CUSTOMER_REQUEST', 'CUSTOMER_ABSENT', 'NO_STOCK', 'ADDRESS_ISSUE', 'NO_CAPACITY', 'CREDIT_HOLD',
        'WEATHER_OR_ROAD', 'OTHER')),
    ADD CONSTRAINT ck_transport_order_redelivery_note CHECK (
        redelivery_note IS NULL OR (btrim(redelivery_note) <> '' AND char_length(redelivery_note) <= 500));

-- One live redelivery per order: a cancelled child frees the slot for another attempt.
CREATE UNIQUE INDEX uq_transport_order_open_redelivery ON tms.transport_order (redelivery_of_order_id)
    WHERE redelivery_of_order_id IS NOT NULL AND status <> 'CANCELLED';

-- The chain of a root, for the next attempt number.
CREATE INDEX ix_transport_order_root_order ON tms.transport_order (company_id, root_order_id)
    WHERE root_order_id IS NOT NULL;

COMMENT ON COLUMN tms.transport_order.redelivery_of_order_id IS
    'The order this one redelivers (V95, ADR-043): created by TMS from a failed or partial delivery.';
COMMENT ON COLUMN tms.transport_order.root_order_id IS
    'The first order of the redelivery chain; the number of every attempt is <root number>-R<attempt>.';

-- ---------------------------------------------------------------------------
-- 3. The redelivery mode, per company
-- ---------------------------------------------------------------------------
ALTER TABLE tms.company_settings
    ADD COLUMN redelivery_mode text NOT NULL DEFAULT 'REOPEN';

ALTER TABLE tms.company_settings ADD CONSTRAINT ck_company_settings_redelivery_mode
    CHECK (redelivery_mode IN ('REOPEN', 'REDELIVERY_ORDER'));

COMMENT ON COLUMN tms.company_settings.redelivery_mode IS
    'What follows a failed or partial delivery (V95, ADR-043): REOPEN (the same order back to the pool, '
    'default) or REDELIVERY_ORDER (a new linked order <root>-R<n> with what is still owed; reopen refused).';

-- ---------------------------------------------------------------------------
-- 4. ORDER_REDELIVERY_CREATED: business outbox and webhook vocabulary (the whole lists, restated)
-- ---------------------------------------------------------------------------
ALTER TABLE tms.business_outbox_event DROP CONSTRAINT ck_business_outbox_event_event_type;
ALTER TABLE tms.business_outbox_event ADD CONSTRAINT ck_business_outbox_event_event_type
    CHECK (event_type IN ('ORDER_CANCELLED', 'INVOICE_APPROVED', 'PAYABLE_EXPORTED', 'PAYABLE_PAID',
                          'ORDER_REDELIVERY_CREATED'));

ALTER TABLE tms.webhook_subscription_event DROP CONSTRAINT ck_webhook_subscription_event_type;
ALTER TABLE tms.webhook_subscription_event ADD CONSTRAINT ck_webhook_subscription_event_type CHECK (
    event_type IN (
        'SHIPMENT_CONFIRMED', 'SHIPMENT_READY', 'SHIPMENT_DISPATCHED', 'SHIPMENT_COMPLETED',
        'SHIPMENT_CANCELLED', 'SHIPMENT_CHANGED', 'DELIVERY_RESULT_RECORDED',
        'TENDER_SENT', 'TENDER_ACCEPTED', 'TENDER_REJECTED', 'TENDER_EXPIRED', 'TENDER_CANCELLED',
        -- V61 (ADR-025 section 4).
        'ORDER_CANCELLED',
        -- V67 (ADR-023 section 2).
        'INVOICE_APPROVED', 'PAYABLE_EXPORTED', 'PAYABLE_PAID',
        -- V95 (ADR-043).
        'ORDER_REDELIVERY_CREATED'));

-- ---------------------------------------------------------------------------
-- 5. Audit vocabulary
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
    'ORDER_REDELIVERY_CREATED'
));
