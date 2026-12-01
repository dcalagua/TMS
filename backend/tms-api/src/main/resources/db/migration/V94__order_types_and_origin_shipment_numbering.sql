-- ============================================================================
-- V94 - Order types and per-origin shipment numbering (ADR-042)
-- ============================================================================
-- Amends V34 section 3. Two numbering rules move closer to the business that owns them:
--
-- 1. tms.order_type - the order's document type as the ERP knows it (PV sales order, TR transfer,
--    DV return...). Each type carries the prefix the TMS order number is formatted with. An order
--    that names a type is numbered <type prefix><installation-wide sequence>; an order without one
--    keeps the company prefix of V34. tms.transport_order.order_type_id records the type (nullable:
--    every order before V94, and every order that names none).
-- 2. tms.origin_shipment_numbering (planning module) - an origin (warehouse) may carry its own
--    shipment prefix with its OWN counter, so CD Callao issues CAL-00000001, CAL-00000002...
--    independently of CD Lurin. An origin without a row keeps V34's behaviour (company prefix +
--    installation-wide tms.shipment_number_seq). The prefix lives here and not on tms.location:
--    numbering shipments is planning's rule, and the location master stays the location master.
-- 3. tms.trip.shipment_number becomes unique per company instead of per installation. Two
--    companies may now both issue CAL-00000001. Every lookup by shipment number is already scoped
--    by company (warehouse dispatch, tenders, tracking), which is what makes this safe.
--
-- Tenancy: p_tenant_company_scope on both new tables (ADR-005). No carrier policy: neither table
-- is read by a carrier session. Nothing is backfilled; existing numbers never change.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. tms.order_type
-- ---------------------------------------------------------------------------
CREATE TABLE tms.order_type (
    id             uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id     uuid        NOT NULL,
    code           text        NOT NULL,
    name           text        NOT NULL,
    number_prefix  text        NOT NULL,
    active         boolean     NOT NULL DEFAULT true,
    version        bigint      NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    created_by     uuid,
    updated_by     uuid,
    CONSTRAINT pk_order_type PRIMARY KEY (id),
    CONSTRAINT uq_order_type_id_company UNIQUE (id, company_id),
    CONSTRAINT uq_order_type_company_code UNIQUE (company_id, code),
    CONSTRAINT fk_order_type_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT ck_order_type_code CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,19}$'),
    CONSTRAINT ck_order_type_name CHECK (btrim(name) <> '' AND char_length(name) <= 120),
    CONSTRAINT ck_order_type_prefix CHECK (number_prefix ~ '^[A-Z][A-Z0-9]{0,5}-$')
);

COMMENT ON TABLE tms.order_type IS
    'The order document types a company receives from its ERP (V94, ADR-042). The prefix of the '
    'type formats the TMS order number; the digits stay the installation-wide sequence.';

ALTER TABLE tms.order_type ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE ON tms.order_type TO tms_app;
REVOKE DELETE ON tms.order_type FROM tms_app;

CREATE POLICY p_tenant_company_scope ON tms.order_type
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

ALTER TABLE tms.transport_order ADD COLUMN order_type_id uuid;

ALTER TABLE tms.transport_order
    ADD CONSTRAINT fk_transport_order_order_type_company FOREIGN KEY (order_type_id, company_id)
        REFERENCES tms.order_type (id, company_id) ON DELETE RESTRICT;

CREATE INDEX ix_transport_order_order_type ON tms.transport_order (order_type_id)
    WHERE order_type_id IS NOT NULL;

COMMENT ON COLUMN tms.transport_order.order_type_id IS
    'The order''s document type (V94, ADR-042); null for orders that named none.';

-- ---------------------------------------------------------------------------
-- 2. tms.origin_shipment_numbering
-- ---------------------------------------------------------------------------
CREATE TABLE tms.origin_shipment_numbering (
    company_id          uuid        NOT NULL,
    origin_location_id  uuid        NOT NULL,
    number_prefix       text        NOT NULL,
    last_value          bigint      NOT NULL DEFAULT 0,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    updated_by          uuid,
    CONSTRAINT pk_origin_shipment_numbering PRIMARY KEY (company_id, origin_location_id),
    CONSTRAINT fk_origin_shipment_numbering_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_origin_shipment_numbering_location FOREIGN KEY (origin_location_id, company_id)
        REFERENCES tms.location (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT uq_origin_shipment_numbering_prefix UNIQUE (company_id, number_prefix),
    CONSTRAINT ck_origin_shipment_numbering_prefix CHECK (number_prefix ~ '^[A-Z][A-Z0-9]{0,5}-$'),
    CONSTRAINT ck_origin_shipment_numbering_value CHECK (last_value >= 0)
);

COMMENT ON TABLE tms.origin_shipment_numbering IS
    'Per-origin shipment numbering (V94, ADR-042): the prefix of the shipments planned from an origin '
    'and the last number issued with it. Incremented with UPDATE ... RETURNING under the row lock, '
    'which serialises concurrent trip creation from the same origin. No row: company prefix and '
    'the installation-wide tms.shipment_number_seq, as before V94.';

ALTER TABLE tms.origin_shipment_numbering ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE ON tms.origin_shipment_numbering TO tms_app;
REVOKE DELETE ON tms.origin_shipment_numbering FROM tms_app;

CREATE POLICY p_tenant_company_scope ON tms.origin_shipment_numbering
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- ---------------------------------------------------------------------------
-- 3. tms.trip.shipment_number unique per company
-- ---------------------------------------------------------------------------
ALTER TABLE tms.trip DROP CONSTRAINT uq_trip_shipment_number;
ALTER TABLE tms.trip ADD CONSTRAINT uq_trip_company_shipment_number UNIQUE (company_id, shipment_number);

COMMENT ON COLUMN tms.trip.shipment_number IS
    'The trip''s identity as an external Shipment: unique per company (V94), assigned once at '
    'creation and never reissued. Formatted by TripService from the origin''s prefix and counter '
    '(tms.origin_shipment_numbering, V94, ADR-042) or, without one, from the company prefix and tms.shipment_number_seq.';
