-- ============================================================================
-- V93 - Cash on delivery: what to collect, what was collected, what was handed in (ADR-041)
-- ============================================================================
-- A mass-consumption distributor sells to small shops that pay the driver at the door. TMS does not
-- move that money (D-01): it RECORDS what the order asked to be collected, what the driver says was
-- collected and how, and what the office counted when the driver handed the cash in. The ERP books
-- the receivable; TMS hands it a reconciled list.
--
-- 1. tms.order_cash_on_delivery (orders module) - the amount an order asks to be collected on
--    delivery, its currency and the methods the customer may pay with. Set by the office or by the
--    sending system with the order (integration API). One per order; replaced in place, versioned.
-- 2. tms.cod_collection (planning module) - append-only. One row per payment the driver took at the
--    door (COLLECTION, positive) or per correction the office booked (ADJUSTMENT, signed, with a
--    reason). Method CREDIT records goods left on credit: it covers the order, it is not money.
--    An optional photo of the voucher lives in the evidence store (ADR-006/ADR-020), never a URL.
-- 3. tms.cod_handover (planning module) - the driver's cash hand-over per trip and currency: what the
--    records say the driver holds in cash and cheques, and what the office counted. Four eyes, as the
--    manual payment of V67: one person records the count, a different one confirms it - checked here
--    as well as in Java. PENDING -> CONFIRMED | REJECTED; at most one live (PENDING or CONFIRMED).
-- 4. COD_COLLECT as a portal action: the carrier records a collection through the same
--    Idempotency-Key receipt as every other portal action (V70). Both receipt constraints are
--    restated with the new value.
-- 5. Audit vocabulary: seven actions and one aggregate, restated whole as every migration since V22
--    does (AuditVocabularyMigrationTest reads the literal list).
--
-- Tenancy: p_tenant_company_scope on every table (ADR-005). Carrier boundary: RESTRICTIVE
-- p_carrier_scope deferring to tms.trip (V57/V70 pattern). A carrier session reads the expected
-- amount of the orders on its own trips and writes nothing there; it reads and inserts collections of
-- its own trips; it reads its own trips' hand-overs and writes none.
--
-- No new permission (ADR-041 section 6): the portal records with portal.delivery:report, the office
-- reads with settlement.invoice:read, records with settlement.payment:record and confirms with
-- settlement.payment:confirm; the expected amount is edited with orders.order:manage.
--
-- Nothing is backfilled and no tenant data is touched.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. tms.order_cash_on_delivery
-- ---------------------------------------------------------------------------
CREATE TABLE tms.order_cash_on_delivery (
    id                uuid          NOT NULL DEFAULT gen_random_uuid(),
    company_id        uuid          NOT NULL,
    order_id          uuid          NOT NULL,
    currency          text          NOT NULL,
    amount            numeric(14,2) NOT NULL,
    -- CASH, TRANSFER, YAPE_PLIN (Peruvian wallets), CHECK, CREDIT (left on the customer's account).
    accepted_methods  text[]        NOT NULL,
    -- OFFICE: typed in TMS. INTEGRATION: sent with the order by the ERP.
    source            text          NOT NULL,
    notes             text,
    version           bigint        NOT NULL DEFAULT 0,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    updated_at        timestamptz   NOT NULL DEFAULT now(),
    created_by        uuid,
    updated_by        uuid,
    CONSTRAINT pk_order_cash_on_delivery PRIMARY KEY (id),
    CONSTRAINT uq_order_cash_on_delivery_order UNIQUE (company_id, order_id),
    CONSTRAINT fk_order_cash_on_delivery_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_cash_on_delivery_order FOREIGN KEY (order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT ck_order_cash_on_delivery_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_order_cash_on_delivery_amount CHECK (amount > 0),
    CONSTRAINT ck_order_cash_on_delivery_methods CHECK (
        cardinality(accepted_methods) BETWEEN 1 AND 5
        AND accepted_methods <@ ARRAY['CASH', 'TRANSFER', 'YAPE_PLIN', 'CHECK', 'CREDIT']::text[]),
    CONSTRAINT ck_order_cash_on_delivery_source CHECK (source IN ('OFFICE', 'INTEGRATION')),
    CONSTRAINT ck_order_cash_on_delivery_notes CHECK (
        notes IS NULL OR (btrim(notes) <> '' AND char_length(notes) <= 500))
);

COMMENT ON TABLE tms.order_cash_on_delivery IS
    'What an order asks to be collected on delivery (V93, ADR-041): currency, amount and accepted methods. '
    'A record for the driver and the office; TMS moves no money (D-01).';

ALTER TABLE tms.order_cash_on_delivery ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE, DELETE ON tms.order_cash_on_delivery TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.order_cash_on_delivery
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- A carrier reads the amount of the orders on its own trips (tms.trip's carrier policy is the
-- predicate of the sub-select) and never writes it.
CREATE POLICY p_carrier_scope ON tms.order_cash_on_delivery AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL
           OR EXISTS (SELECT 1
                        FROM tms.trip_order_assignment a
                        JOIN tms.trip t ON t.id = a.trip_id
                       WHERE a.order_id = order_cash_on_delivery.order_id))
    WITH CHECK (tms.current_carrier_id() IS NULL);

-- ---------------------------------------------------------------------------
-- 2. tms.cod_collection
-- ---------------------------------------------------------------------------
CREATE TABLE tms.cod_collection (
    id                       uuid          NOT NULL DEFAULT gen_random_uuid(),
    company_id               uuid          NOT NULL,
    trip_id                  uuid          NOT NULL,
    trip_stop_id             uuid          NOT NULL,
    order_id                 uuid          NOT NULL,
    -- COLLECTION: taken at the door (amount > 0). ADJUSTMENT: an office correction (amount <> 0).
    kind                     text          NOT NULL,
    method                   text          NOT NULL,
    currency                 text          NOT NULL,
    amount                   numeric(14,2) NOT NULL,
    -- The operation number of a transfer or wallet payment, the cheque number, a receipt number.
    reference                text,
    notes                    text,
    -- Why the office corrected a collection. Required for an ADJUSTMENT, absent otherwise.
    reason                   text,
    -- When the money changed hands, on the phone's clock (offline-safe).
    collected_at             timestamptz   NOT NULL,
    source                   text          NOT NULL,
    recorded_by_app_user_id  uuid          NOT NULL,
    voucher_storage_key      text,
    voucher_content_type     text,
    voucher_size_bytes       bigint,
    voucher_checksum         text,
    created_at               timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_cod_collection PRIMARY KEY (id),
    CONSTRAINT uq_cod_collection_id_company UNIQUE (id, company_id),
    CONSTRAINT fk_cod_collection_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cod_collection_trip_company FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_cod_collection_stop_company FOREIGN KEY (trip_stop_id, company_id)
        REFERENCES tms.trip_stop (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_cod_collection_order_company FOREIGN KEY (order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_cod_collection_user FOREIGN KEY (recorded_by_app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_cod_collection_kind CHECK (kind IN ('COLLECTION', 'ADJUSTMENT')),
    CONSTRAINT ck_cod_collection_method CHECK (method IN ('CASH', 'TRANSFER', 'YAPE_PLIN', 'CHECK', 'CREDIT')),
    CONSTRAINT ck_cod_collection_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_cod_collection_amount CHECK (
        (kind = 'COLLECTION' AND amount > 0) OR (kind = 'ADJUSTMENT' AND amount <> 0)),
    CONSTRAINT ck_cod_collection_reason CHECK (
        (kind = 'ADJUSTMENT') = (reason IS NOT NULL)
        AND (reason IS NULL OR (btrim(reason) <> '' AND char_length(reason) <= 500))),
    CONSTRAINT ck_cod_collection_reference CHECK (
        reference IS NULL OR (btrim(reference) <> '' AND char_length(reference) <= 100)),
    CONSTRAINT ck_cod_collection_notes CHECK (
        notes IS NULL OR (btrim(notes) <> '' AND char_length(notes) <= 500)),
    -- The portal is a carrier at the door; an adjustment is always the office's.
    CONSTRAINT ck_cod_collection_source CHECK (
        source IN ('CARRIER_PORTAL', 'OFFICE') AND (kind = 'COLLECTION' OR source = 'OFFICE')),
    CONSTRAINT ck_cod_collection_voucher_complete CHECK (
        (voucher_storage_key IS NULL) = (voucher_content_type IS NULL)
        AND (voucher_storage_key IS NULL) = (voucher_size_bytes IS NULL))
);

CREATE INDEX ix_cod_collection_trip ON tms.cod_collection (company_id, trip_id);
CREATE INDEX ix_cod_collection_order ON tms.cod_collection (company_id, order_id);

COMMENT ON TABLE tms.cod_collection IS
    'Cash on delivery as recorded (V93, ADR-041): each payment taken at the door and each office '
    'correction. Append-only - a mistake is corrected by an ADJUSTMENT, never by an edit.';

ALTER TABLE tms.cod_collection ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT ON tms.cod_collection TO tms_app;
REVOKE UPDATE, DELETE ON tms.cod_collection FROM tms_app;

CREATE POLICY p_tenant_company_scope ON tms.cod_collection
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

CREATE POLICY p_carrier_scope ON tms.cod_collection AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id))
    WITH CHECK (tms.current_carrier_id() IS NULL
                OR (kind = 'COLLECTION' AND EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id)));

-- ---------------------------------------------------------------------------
-- 3. tms.cod_handover
-- ---------------------------------------------------------------------------
CREATE TABLE tms.cod_handover (
    id                         uuid          NOT NULL DEFAULT gen_random_uuid(),
    company_id                 uuid          NOT NULL,
    trip_id                    uuid          NOT NULL,
    -- The driver of the trip when the count was recorded: who handed the cash in.
    driver_id                  uuid,
    currency                   text          NOT NULL,
    -- What the collections say the driver holds in cash and cheques, frozen at the count.
    expected_amount            numeric(14,2) NOT NULL,
    -- What the office counted.
    handed_amount              numeric(14,2) NOT NULL,
    difference                 numeric(14,2) GENERATED ALWAYS AS (handed_amount - expected_amount) STORED,
    status                     text          NOT NULL DEFAULT 'PENDING',
    notes                      text,
    recorded_by_app_user_id    uuid          NOT NULL,
    recorded_at                timestamptz   NOT NULL,
    confirmed_by_app_user_id   uuid,
    confirmed_at               timestamptz,
    rejected_by_app_user_id    uuid,
    rejected_at                timestamptz,
    rejection_reason           text,
    version                    bigint        NOT NULL DEFAULT 0,
    created_at                 timestamptz   NOT NULL DEFAULT now(),
    updated_at                 timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_cod_handover PRIMARY KEY (id),
    CONSTRAINT fk_cod_handover_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cod_handover_trip_company FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_cod_handover_recorded_by FOREIGN KEY (recorded_by_app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cod_handover_confirmed_by FOREIGN KEY (confirmed_by_app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_cod_handover_rejected_by FOREIGN KEY (rejected_by_app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_cod_handover_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_cod_handover_amounts CHECK (expected_amount >= 0 AND handed_amount >= 0),
    CONSTRAINT ck_cod_handover_status CHECK (status IN ('PENDING', 'CONFIRMED', 'REJECTED')),
    CONSTRAINT ck_cod_handover_notes CHECK (
        notes IS NULL OR (btrim(notes) <> '' AND char_length(notes) <= 500)),
    -- The state and its stamps agree: a confirmation names its confirmer, a rejection its reason.
    CONSTRAINT ck_cod_handover_state CHECK (
        CASE status
            WHEN 'PENDING' THEN confirmed_by_app_user_id IS NULL AND rejected_by_app_user_id IS NULL
            WHEN 'CONFIRMED' THEN confirmed_by_app_user_id IS NOT NULL AND confirmed_at IS NOT NULL
                                  AND rejected_by_app_user_id IS NULL
            ELSE rejected_by_app_user_id IS NOT NULL AND rejected_at IS NOT NULL
                 AND rejection_reason IS NOT NULL AND btrim(rejection_reason) <> ''
                 AND char_length(rejection_reason) <= 500 AND confirmed_by_app_user_id IS NULL
        END),
    -- Four eyes (V67's rule): whoever counted the cash does not confirm the count.
    CONSTRAINT ck_cod_handover_four_eyes CHECK (
        confirmed_by_app_user_id IS NULL OR confirmed_by_app_user_id <> recorded_by_app_user_id)
);

-- One live hand-over per trip and currency; a rejected one leaves room for the recount.
CREATE UNIQUE INDEX uq_cod_handover_live ON tms.cod_handover (company_id, trip_id, currency)
    WHERE status IN ('PENDING', 'CONFIRMED');

COMMENT ON TABLE tms.cod_handover IS
    'The driver''s cash hand-over per trip and currency (V93, ADR-041): expected from the collections, '
    'counted by one person, confirmed by another. A record; TMS moves no money (D-01).';

ALTER TABLE tms.cod_handover ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE ON tms.cod_handover TO tms_app;
REVOKE DELETE ON tms.cod_handover FROM tms_app;

CREATE POLICY p_tenant_company_scope ON tms.cod_handover
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

CREATE POLICY p_carrier_scope ON tms.cod_handover AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id))
    WITH CHECK (tms.current_carrier_id() IS NULL);

-- ---------------------------------------------------------------------------
-- 4. COD_COLLECT as a portal action
-- ---------------------------------------------------------------------------
ALTER TABLE tms.portal_action_receipt DROP CONSTRAINT ck_portal_action_receipt_action;
ALTER TABLE tms.portal_action_receipt ADD CONSTRAINT ck_portal_action_receipt_action CHECK (action IN (
    'STOP_ARRIVE', 'STOP_START_SERVICE', 'STOP_COMPLETE', 'STOP_FAIL', 'DELIVERY_RECORD',
    'INCIDENT_REPORT', 'COD_COLLECT'));

ALTER TABLE tms.portal_action_receipt DROP CONSTRAINT ck_portal_action_receipt_target;
ALTER TABLE tms.portal_action_receipt ADD CONSTRAINT ck_portal_action_receipt_target CHECK (
    CASE
        WHEN action IN ('STOP_ARRIVE', 'STOP_START_SERVICE', 'STOP_COMPLETE', 'STOP_FAIL')
            THEN trip_stop_id IS NOT NULL AND order_id IS NULL
        WHEN action IN ('DELIVERY_RECORD', 'COD_COLLECT') THEN trip_stop_id IS NOT NULL AND order_id IS NOT NULL
        ELSE order_id IS NULL
    END);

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
    'COD_HANDOVER_REJECTED'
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
    'COD_HANDOVER'
));
