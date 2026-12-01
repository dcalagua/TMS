-- ============================================================================
-- V92 - Order connectors II: Jumpseller, Tiendanube (Nuvemshop) and SAP Business One (ADR-038 addendum)
-- ============================================================================
-- Numbered V92 because V91 is reserved by a parallel branch; the integrator renumbers to the next free
-- version when the branches meet (Flyway accepts the gap; only the textual contiguity guard in
-- MigrationConventionTest notices it on this branch alone).
--
-- Three more platforms on the V87 order connector, through the same doors (OrderIntakePort,
-- LocationIntakePort, OrderHoldPort) and the same event log:
--
--   JUMPSELLER  shop -> TMS signed webhook (Jumpseller-Hmac-Sha256, the store's hooks token). Nothing new
--               to store: the hooks token is the connector secret.
--   TIENDANUBE  shop -> TMS signed webhook (x-linkedstore-hmac-sha256, the app secret) that carries only
--               ids; TMS then reads the order from the Tiendanube REST API with the store's access token.
--               New: the store id (the webhook's store_id must match it) and that access token, a second
--               secret sealed with the same V35 vault and never returned.
--   SAP_B1      TMS -> SAP Business One Service Layer pull, like Odoo: CompanyDB, user and password
--               (the connector secret), sales orders or deliveries, optional write-back of the tracking
--               link into Comments or a user-defined field, and an optional pinned certificate
--               fingerprint for the self-signed certificates B1 Service Layer usually runs with.
--
-- 1. ck_order_connector_type gains the three values (dropped and re-added from its V87 definition).
-- 2. Columns for the store id, the access token and SAP B1, each family checked against its type.
-- 3. The poller's partial index covers both pulled types.
--
-- No table is created, no grant or policy changes (tms_app already holds SELECT, INSERT, UPDATE on
-- tms.order_connector, and its tenant and carrier policies apply to the new columns), no permission is
-- added and no tenant data is touched.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. The platforms
-- ---------------------------------------------------------------------------
ALTER TABLE tms.order_connector DROP CONSTRAINT ck_order_connector_type;
ALTER TABLE tms.order_connector ADD CONSTRAINT ck_order_connector_type CHECK (connector_type IN (
    'SHOPIFY', 'WOOCOMMERCE', 'ODOO', 'JUMPSELLER', 'TIENDANUBE', 'SAP_B1'));

-- ---------------------------------------------------------------------------
-- 2. What the new platforms need
-- ---------------------------------------------------------------------------
ALTER TABLE tms.order_connector
    -- Tiendanube: the store ("user_id" of the app installation). A webhook whose store_id differs is
    -- refused: one app secret signs the webhooks of every store that installed the app.
    ADD COLUMN tiendanube_store_id     text,
    -- Tiendanube: the REST API access token of that installation. Same vault and shape as the secret.
    ADD COLUMN api_token_ciphertext    text,
    ADD COLUMN api_token_algorithm     text,
    ADD COLUMN api_token_hint          text,
    -- SAP Business One Service Layer: https://host:50000 (the /b1s/v1 path is added by TMS).
    ADD COLUMN sapb1_base_url          text,
    ADD COLUMN sapb1_company_db        text,
    ADD COLUMN sapb1_username          text,
    -- Which documents become transport orders: open sales orders or open deliveries.
    ADD COLUMN sapb1_document          text,
    -- Opt-in: write the customer tracking link back into the document.
    ADD COLUMN sapb1_write_back        boolean NOT NULL DEFAULT false,
    -- Where: NULL = the document's Comments (appended), else a user-defined field U_xxx TMS owns.
    ADD COLUMN sapb1_write_back_field  text,
    -- Optional: the SHA-256 of the Service Layer's certificate (64 hex). When set, exactly that
    -- certificate is trusted for this connector - a self-signed one included - instead of the JDK
    -- trust store. TLS verification is never switched off.
    ADD COLUMN sapb1_tls_sha256        text;

ALTER TABLE tms.order_connector ADD CONSTRAINT ck_order_connector_tiendanube CHECK (
    (connector_type = 'TIENDANUBE' AND tiendanube_store_id IS NOT NULL AND tiendanube_store_id ~ '^[0-9]{1,20}$')
    OR (connector_type <> 'TIENDANUBE' AND tiendanube_store_id IS NULL AND api_token_ciphertext IS NULL));

ALTER TABLE tms.order_connector ADD CONSTRAINT ck_order_connector_api_token CHECK (
    (api_token_ciphertext IS NULL AND api_token_algorithm IS NULL AND api_token_hint IS NULL)
    OR (api_token_ciphertext IS NOT NULL AND api_token_algorithm = 'aes-gcm-256' AND api_token_hint IS NOT NULL));

-- An enabled Tiendanube connector can read the orders its webhooks announce.
ALTER TABLE tms.order_connector ADD CONSTRAINT ck_order_connector_enabled_api_token CHECK (
    connector_type <> 'TIENDANUBE' OR enabled = false OR api_token_ciphertext IS NOT NULL);

-- A SAP B1 connector names the Service Layer it reads; no other type names one.
ALTER TABLE tms.order_connector ADD CONSTRAINT ck_order_connector_sapb1 CHECK (
    (connector_type = 'SAP_B1' AND sapb1_base_url IS NOT NULL AND sapb1_company_db IS NOT NULL
         AND sapb1_username IS NOT NULL AND sapb1_document IN ('ORDERS', 'DELIVERY_NOTES'))
    OR (connector_type <> 'SAP_B1' AND sapb1_base_url IS NULL AND sapb1_company_db IS NULL
         AND sapb1_username IS NULL AND sapb1_document IS NULL AND sapb1_write_back = false
         AND sapb1_write_back_field IS NULL AND sapb1_tls_sha256 IS NULL));

ALTER TABLE tms.order_connector ADD CONSTRAINT ck_order_connector_sapb1_text CHECK (
    coalesce(char_length(sapb1_base_url), 0) <= 300 AND coalesce(char_length(sapb1_company_db), 0) <= 120
    AND coalesce(char_length(sapb1_username), 0) <= 200
    AND (sapb1_write_back_field IS NULL OR sapb1_write_back_field ~ '^U_[A-Za-z0-9_]{1,50}$')
    AND (sapb1_tls_sha256 IS NULL OR sapb1_tls_sha256 ~ '^[0-9a-f]{64}$'));

COMMENT ON COLUMN tms.order_connector.api_token_ciphertext IS
    'Tiendanube REST access token: AES-256-GCM, base64(iv || ciphertext+tag), key tms.integration.webhooks.secret-key '
    '(V35 vault). Never returned.';
COMMENT ON COLUMN tms.order_connector.sapb1_tls_sha256 IS
    'SHA-256 (lower-case hex) of the SAP B1 Service Layer certificate trusted for this connector only. NULL = the JDK '
    'trust store. Verification is never disabled.';

-- ---------------------------------------------------------------------------
-- 3. The poller's claim covers Odoo and SAP B1
-- ---------------------------------------------------------------------------
DROP INDEX tms.ix_order_connector_poll_due;
CREATE INDEX ix_order_connector_poll_due ON tms.order_connector (next_poll_at)
    WHERE connector_type IN ('ODOO', 'SAP_B1') AND enabled;

COMMENT ON TABLE tms.order_connector IS
    'An order source configured per company (V87/V92, ADR-038): Shopify, WooCommerce, Jumpseller and Tiendanube by '
    'signed webhook, Odoo and SAP Business One by pull. Writes only through the inbound order/location intake and '
    'the order hold port.';
