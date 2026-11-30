-- ============================================================================
-- V88 - Order connectors: Shopify, WooCommerce and Odoo (ADR-038)
-- ============================================================================
-- Until now an order reached TMS from a person (screen, spreadsheet, AI intake) or from a partner
-- system that had written code against the inbound API (INBOUND_API_V1.md). A shop on Shopify or
-- WooCommerce, or a company running Odoo, has no developer to write that code. An order connector
-- is the code, written once inside TMS:
--
--   tms.order_connector        one configured source per company: its type, the origin it ships
--                              from, the mapping options and the encrypted secret that proves a
--                              webhook came from the shop (Shopify, WooCommerce) or that opens the
--                              ERP (Odoo API key)
--   tms.order_connector_event  every delivery received or every record pulled: what it was, what TMS
--                              did with it (CREATED / UPDATED / UNCHANGED / HELD / SKIPPED / FAILED)
--                              and the order it produced. Idempotent on
--                              (connector, topic, external id, payload hash): a platform retry or a
--                              replayed capture is recognised and answered without doing anything.
--
-- A connector writes ONLY through the existing doors: OrderIntakePort and LocationIntakePort (the
-- same code path as POST /integration/v1/orders and /locations), and OrderHoldPort for a
-- cancellation, which becomes a hold and never a silent cancel (ADR-025 D-03). Each connector is
-- backed by an integration credential (tms.integration_client) it acts as, so every row it writes
-- is attributed exactly like a partner's, and revoking that credential stops the connector.
--
-- The secret is AES-256-GCM ciphertext under tms.integration.webhooks.secret-key, the same vault as
-- the outbound webhook secrets (V35). A raw payload is kept ONLY while its event is not processed
-- successfully (RECEIVED, FAILED): it is what a retry re-reads, and it is cleared the moment the
-- event succeeds or is skipped, so customer addresses do not accumulate here.
--
-- No new permission: administration is integration.client:read / integration.client:manage.
-- Nothing is seeded and no tenant data is touched.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. The connector
-- ---------------------------------------------------------------------------
CREATE TABLE tms.order_connector (
    id                         uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id                 uuid        NOT NULL,
    connector_type             text        NOT NULL,
    name                       text        NOT NULL,
    -- transport_order.external_source of every order this connector writes, fixed at creation
    -- ("SHOPIFY-1A2B3C4D"): two shops whose order numbers collide never meet.
    external_source            text        NOT NULL,
    enabled                    boolean     NOT NULL DEFAULT false,
    -- The credential the connector acts as (scopes integration.order:write, integration.location:write).
    integration_client_id      uuid        NOT NULL,
    -- The origin every order ships from.
    origin_id                  uuid        NOT NULL,
    default_priority           text        NOT NULL DEFAULT 'NORMAL',
    -- The service date is the platform's order date (in the company's zone) plus this many days,
    -- unless the order carries an explicit delivery date (note attribute / meta "delivery_date").
    service_date_offset_days   integer     NOT NULL DEFAULT 1,
    mark_ready_for_planning    boolean     NOT NULL DEFAULT false,
    -- ISO 3166-1 alpha-2 used when the shipping address carries no country.
    default_country            text,
    -- Ask the geocoding port (V79) for coordinates of a NEW destination that arrives without them.
    geocode_destinations       boolean     NOT NULL DEFAULT false,
    -- Status mapping, comma separated platform values. accept: create or update the order;
    -- cancel: place a hold. Anything else is SKIPPED and logged.
    accept_statuses            text        NOT NULL,
    cancel_statuses            text        NOT NULL DEFAULT '',
    -- Odoo (pull) only.
    odoo_base_url              text,
    odoo_database              text,
    odoo_username              text,
    odoo_write_back            boolean     NOT NULL DEFAULT false,
    -- The poll: an opaque cursor (Odoo write_date), when the next poll is due (also the lease that
    -- SKIP LOCKED claiming writes), and what the last one said.
    poll_cursor                text,
    next_poll_at               timestamptz,
    last_polled_at             timestamptz,
    last_poll_error            text,
    -- The shop's signing secret (Shopify app secret, WooCommerce webhook secret) or the Odoo API key.
    secret_ciphertext          text,
    secret_algorithm           text,
    secret_hint                text,
    last_event_at              timestamptz,
    created_at                 timestamptz NOT NULL DEFAULT now(),
    updated_at                 timestamptz NOT NULL DEFAULT now(),
    created_by                 uuid,
    updated_by                 uuid,
    version                    bigint      NOT NULL DEFAULT 0,

    CONSTRAINT pk_order_connector PRIMARY KEY (id),
    CONSTRAINT uq_order_connector_id_company UNIQUE (id, company_id),
    CONSTRAINT uq_order_connector_name UNIQUE (company_id, name),
    CONSTRAINT uq_order_connector_external_source UNIQUE (company_id, external_source),
    CONSTRAINT uq_order_connector_client UNIQUE (integration_client_id),
    CONSTRAINT fk_order_connector_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_connector_client FOREIGN KEY (integration_client_id, company_id)
        REFERENCES tms.integration_client (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_connector_origin FOREIGN KEY (origin_id, company_id)
        REFERENCES tms.location (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_connector_created_by FOREIGN KEY (created_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_connector_updated_by FOREIGN KEY (updated_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_order_connector_type CHECK (connector_type IN ('SHOPIFY', 'WOOCOMMERCE', 'ODOO')),
    CONSTRAINT ck_order_connector_name CHECK (btrim(name) <> '' AND char_length(name) <= 120),
    CONSTRAINT ck_order_connector_external_source CHECK (external_source ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$'),
    CONSTRAINT ck_order_connector_priority CHECK (default_priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
    CONSTRAINT ck_order_connector_offset CHECK (service_date_offset_days BETWEEN 0 AND 30),
    CONSTRAINT ck_order_connector_country CHECK (default_country IS NULL OR default_country ~ '^[A-Z]{2}$'),
    CONSTRAINT ck_order_connector_statuses CHECK (
        char_length(accept_statuses) <= 300 AND char_length(cancel_statuses) <= 300
        AND accept_statuses ~ '^[a-z0-9_,-]*$' AND cancel_statuses ~ '^[a-z0-9_,-]*$'),
    -- An Odoo connector names the server it reads; a webhook connector names none.
    CONSTRAINT ck_order_connector_odoo CHECK (
        (connector_type = 'ODOO' AND odoo_base_url IS NOT NULL AND odoo_database IS NOT NULL
             AND odoo_username IS NOT NULL)
        OR (connector_type <> 'ODOO' AND odoo_base_url IS NULL AND odoo_database IS NULL
             AND odoo_username IS NULL AND odoo_write_back = false)),
    CONSTRAINT ck_order_connector_odoo_text CHECK (
        coalesce(char_length(odoo_base_url), 0) <= 300 AND coalesce(char_length(odoo_database), 0) <= 120
        AND coalesce(char_length(odoo_username), 0) <= 200 AND coalesce(char_length(poll_cursor), 0) <= 64
        AND coalesce(char_length(last_poll_error), 0) <= 1000),
    -- Ciphertext, algorithm and hint travel together; an enabled connector has a secret.
    CONSTRAINT ck_order_connector_secret CHECK (
        (secret_ciphertext IS NULL AND secret_algorithm IS NULL AND secret_hint IS NULL)
        OR (secret_ciphertext IS NOT NULL AND secret_algorithm = 'aes-gcm-256' AND secret_hint IS NOT NULL)),
    CONSTRAINT ck_order_connector_enabled_secret CHECK (enabled = false OR secret_ciphertext IS NOT NULL)
);

CREATE INDEX ix_order_connector_company ON tms.order_connector (company_id);
-- The poller's claim: enabled Odoo connectors that are due.
CREATE INDEX ix_order_connector_poll_due ON tms.order_connector (next_poll_at)
    WHERE connector_type = 'ODOO' AND enabled;

COMMENT ON TABLE tms.order_connector IS
    'An order source configured per company (V88, ADR-038): Shopify and WooCommerce by signed webhook, Odoo by '
    'JSON-RPC pull. Writes only through the inbound order/location intake and the order hold port.';
COMMENT ON COLUMN tms.order_connector.secret_ciphertext IS
    'AES-256-GCM, base64(iv || ciphertext+tag), key tms.integration.webhooks.secret-key (V35 vault). Never returned.';

-- ---------------------------------------------------------------------------
-- 2. What each connector received, and what TMS did with it
-- ---------------------------------------------------------------------------
CREATE TABLE tms.order_connector_event (
    id                   uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id           uuid        NOT NULL,
    connector_id         uuid        NOT NULL,
    -- The platform's name for what happened: orders/create, order.updated, stock.picking ...
    topic                text        NOT NULL,
    external_id          text        NOT NULL,
    -- What a person calls it on the platform: "#1001", "WH/OUT/00012".
    external_number      text,
    payload_hash         text        NOT NULL,
    -- Kept only while RECEIVED or FAILED (see the header); NULL once processed.
    payload              text,
    -- The platform's own last-modified instant; an older one than the last applied is SKIPPED as stale.
    source_updated_at    timestamptz,
    status               text        NOT NULL DEFAULT 'RECEIVED',
    detail               text,
    order_id             uuid,
    order_number         text,
    attempts             integer     NOT NULL DEFAULT 0,
    received_at          timestamptz NOT NULL DEFAULT now(),
    processed_at         timestamptz,
    -- Odoo write-back (chatter messages): when TMS told Odoo the order was registered / delivered.
    written_back_at      timestamptz,
    delivered_written_back_at timestamptz,
    version              bigint      NOT NULL DEFAULT 0,

    CONSTRAINT pk_order_connector_event PRIMARY KEY (id),
    CONSTRAINT uq_order_connector_event_delivery UNIQUE (connector_id, topic, external_id, payload_hash),
    CONSTRAINT fk_order_connector_event_connector FOREIGN KEY (connector_id, company_id)
        REFERENCES tms.order_connector (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_connector_event_order FOREIGN KEY (order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT ck_order_connector_event_status CHECK (status IN (
        'RECEIVED', 'CREATED', 'UPDATED', 'UNCHANGED', 'HELD', 'SKIPPED', 'FAILED')),
    CONSTRAINT ck_order_connector_event_text CHECK (
        btrim(topic) <> '' AND char_length(topic) <= 60
        AND btrim(external_id) <> '' AND char_length(external_id) <= 128
        AND coalesce(char_length(external_number), 0) <= 128
        AND payload_hash ~ '^[0-9a-f]{64}$'
        AND coalesce(char_length(detail), 0) <= 1000
        AND coalesce(char_length(order_number), 0) <= 64
        AND coalesce(octet_length(payload), 0) <= 1048576),
    CONSTRAINT ck_order_connector_event_attempts CHECK (attempts >= 0),
    -- The payload is evidence for a retry, not an archive.
    CONSTRAINT ck_order_connector_event_payload CHECK (payload IS NULL OR status IN ('RECEIVED', 'FAILED'))
);

CREATE INDEX ix_order_connector_event_connector ON tms.order_connector_event (connector_id, received_at DESC);
CREATE INDEX ix_order_connector_event_company ON tms.order_connector_event (company_id, received_at DESC);
CREATE INDEX ix_order_connector_event_external ON tms.order_connector_event (connector_id, external_id, received_at DESC);
CREATE INDEX ix_order_connector_event_order ON tms.order_connector_event (order_id) WHERE order_id IS NOT NULL;

COMMENT ON TABLE tms.order_connector_event IS
    'Every webhook delivery or pulled record of an order connector and its outcome (V88, ADR-038). Idempotent on '
    '(connector, topic, external id, payload hash).';

-- ---------------------------------------------------------------------------
-- 3. Tenant isolation (ADR-005), the carrier boundary (ADR-018) and least privilege (V50)
-- ---------------------------------------------------------------------------
ALTER TABLE tms.order_connector ENABLE ROW LEVEL SECURITY;
ALTER TABLE tms.order_connector_event ENABLE ROW LEVEL SECURITY;

-- A connector is switched off, never deleted: its events and the orders it wrote point at it.
REVOKE DELETE ON tms.order_connector FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.order_connector TO tms_app;
-- An event is updated by its processing and by a retry; it is never deleted.
REVOKE DELETE ON tms.order_connector_event FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.order_connector_event TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.order_connector FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());
CREATE POLICY p_tenant_company_scope ON tms.order_connector_event FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- A carrier-portal session has no business with a shop's configuration or its customers' orders.
CREATE POLICY p_carrier_scope ON tms.order_connector AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);
CREATE POLICY p_carrier_scope ON tms.order_connector_event AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);
