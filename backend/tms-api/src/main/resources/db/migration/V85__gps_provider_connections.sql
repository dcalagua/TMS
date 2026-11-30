-- TMS by EBIM - V85 GPS provider connections (ADR-007 addendum, 2026-11-30).
--
-- The first vendor adapters. A company connects its own telematics account - Geotab (MyGeotab
-- JSON-RPC), Wialon (Gurtam Remote API, which most LatAm "GPS" resellers run underneath) or any other
-- vendor that can push over HTTP (Sitrack, Wisetrack, Tracktec, ...) through a signed generic webhook -
-- and maps the vendor's devices to its own vehicles. Positions still go through the one intake
-- (TrackingIntakePort, strict sampling) and only for a vehicle whose trip is IN_TRANSIT; a position
-- still never moves a lifecycle (ADR-007, ADR-033).
--
--   tms.gps_provider_connection   one vendor account of one company: provider, endpoint, the sealed
--                                 credential, poll cadence, and the poller's own bookkeeping
--   tms.gps_device_mapping        vendor device -> TMS vehicle, per connection. A row with no vehicle
--                                 is a device the generic webhook has seen and nobody has mapped yet
--
-- Secrets: the credential (Geotab user and secret, Wialon token, the webhook signing secret) is
-- stored as AES-256-GCM ciphertext under the deployment key that already seals outbound webhook
-- secrets (V35, TMS_WEBHOOK_SECRET_KEY) - the server has to USE the secret, so it cannot be a hash.
-- Only a four-character hint is ever rendered.
--
-- What is NOT here:
--   * no new permission: connecting a vendor's account is issuing/holding a machine credential, which
--     is what integration.client:read / integration.client:manage already govern;
--   * no change to tms.tracking_position: provider stays a slug ('geotab', 'wialon', or the generic
--     connection's own slug such as 'sitrack');
--   * no raw vendor payload: ADR-007's rule stands.

-- ---------------------------------------------------------------------------
-- 1. The connection
-- ---------------------------------------------------------------------------
CREATE TABLE tms.gps_provider_connection (
    id                       uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id               uuid        NOT NULL,
    provider                 text        NOT NULL,
    display_name             text        NOT NULL,
    enabled                  boolean     NOT NULL DEFAULT true,
    -- The slug written as tms.tracking_position.provider for every point this connection supplies.
    source_slug              text        NOT NULL,
    -- Geotab server (my.geotab.com by default) or the Wialon host; NULL for the generic webhook.
    endpoint_url             text,
    -- Non-secret account name shown on the screen: the Geotab database, a Wialon account label.
    account_label            text,
    -- base64(iv || ciphertext+tag) of the credential document; see the header.
    credential_ciphertext    text,
    credential_hint          text,
    credential_updated_at    timestamptz,
    -- GENERIC_WEBHOOK only: dotted paths that locate the fields in the vendor's own document.
    field_mapping            jsonb,
    poll_interval_seconds    integer     NOT NULL DEFAULT 60,
    -- The poller's bookkeeping. next_poll_at is advanced in the claiming statement itself, so two
    -- instances never poll the same account in the same window; the lease covers a node that dies.
    next_poll_at             timestamptz,
    poll_lease_until         timestamptz,
    poll_cursor              timestamptz,
    last_poll_at             timestamptz,
    last_poll_status         text,
    last_poll_error          text,
    last_poll_positions      integer,
    consecutive_failures     integer     NOT NULL DEFAULT 0,
    circuit_open_until       timestamptz,
    last_received_at         timestamptz,
    version                  bigint      NOT NULL DEFAULT 0,
    created_at               timestamptz NOT NULL DEFAULT now(),
    updated_at               timestamptz NOT NULL DEFAULT now(),
    created_by               uuid,
    updated_by               uuid,

    CONSTRAINT pk_gps_provider_connection PRIMARY KEY (id),
    CONSTRAINT uq_gps_provider_connection_id_company UNIQUE (id, company_id),
    CONSTRAINT fk_gps_provider_connection_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_gps_provider_connection_created_by FOREIGN KEY (created_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_gps_provider_connection_updated_by FOREIGN KEY (updated_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_gps_provider_connection_provider CHECK (provider IN ('GEOTAB', 'WIALON', 'GENERIC_WEBHOOK')),
    CONSTRAINT ck_gps_provider_connection_display_name CHECK (
        btrim(display_name) <> '' AND char_length(display_name) <= 80),
    CONSTRAINT ck_gps_provider_connection_source_slug CHECK (source_slug ~ '^[a-z0-9][a-z0-9._-]{1,63}$'),
    CONSTRAINT ck_gps_provider_connection_endpoint CHECK (
        endpoint_url IS NULL OR (char_length(endpoint_url) <= 300 AND endpoint_url ~ '^https?://')),
    CONSTRAINT ck_gps_provider_connection_account_label CHECK (
        account_label IS NULL OR char_length(account_label) <= 120),
    CONSTRAINT ck_gps_provider_connection_hint CHECK (
        credential_hint IS NULL OR char_length(credential_hint) <= 8),
    CONSTRAINT ck_gps_provider_connection_mapping CHECK (
        field_mapping IS NULL OR jsonb_typeof(field_mapping) = 'object'),
    CONSTRAINT ck_gps_provider_connection_interval CHECK (poll_interval_seconds BETWEEN 30 AND 3600),
    CONSTRAINT ck_gps_provider_connection_status CHECK (last_poll_status IS NULL OR last_poll_status IN (
        'OK', 'FAILED', 'AUTH_FAILED', 'RATE_LIMITED', 'SKIPPED_SUSPENDED', 'CIRCUIT_OPEN')),
    CONSTRAINT ck_gps_provider_connection_error CHECK (
        last_poll_error IS NULL OR char_length(last_poll_error) <= 500),
    CONSTRAINT ck_gps_provider_connection_failures CHECK (consecutive_failures >= 0),
    CONSTRAINT ck_gps_provider_connection_positions CHECK (
        last_poll_positions IS NULL OR last_poll_positions >= 0)
);

CREATE UNIQUE INDEX uq_gps_provider_connection_company_name
    ON tms.gps_provider_connection (company_id, lower(display_name));

-- The poller's only question, across every tenant: which polled accounts are due. Partial, so its
-- size is the number of polled accounts and never includes webhook connections.
CREATE INDEX ix_gps_provider_connection_due
    ON tms.gps_provider_connection (next_poll_at NULLS FIRST)
    WHERE enabled AND provider <> 'GENERIC_WEBHOOK';

COMMENT ON TABLE tms.gps_provider_connection IS
    'One telematics vendor account of one company (V85, ADR-007 addendum). The credential is sealed '
    'with the V35 deployment key and only its hint is ever shown. Positions it supplies go through the '
    'tracking intake and only for vehicles on a trip IN_TRANSIT; they never move a lifecycle.';
COMMENT ON COLUMN tms.gps_provider_connection.credential_ciphertext IS
    'AES-256-GCM, base64(iv || ciphertext+tag), key = tms.integration.webhooks.secret-key. Not a hash: '
    'the server must present the secret to the vendor (or compute an HMAC with it).';

-- ---------------------------------------------------------------------------
-- 2. Device -> vehicle
-- ---------------------------------------------------------------------------
CREATE TABLE tms.gps_device_mapping (
    id                    uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id            uuid        NOT NULL,
    connection_id         uuid        NOT NULL,
    external_device_id    text        NOT NULL,
    external_device_name  text,
    vehicle_id            uuid,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    created_by            uuid,
    updated_by            uuid,

    CONSTRAINT pk_gps_device_mapping PRIMARY KEY (id),
    CONSTRAINT uq_gps_device_mapping_device UNIQUE (connection_id, external_device_id),
    -- CASCADE: a mapping means nothing without its connection.
    CONSTRAINT fk_gps_device_mapping_connection FOREIGN KEY (connection_id, company_id)
        REFERENCES tms.gps_provider_connection (id, company_id) ON DELETE CASCADE,
    CONSTRAINT fk_gps_device_mapping_vehicle FOREIGN KEY (vehicle_id, company_id)
        REFERENCES tms.vehicle (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_gps_device_mapping_created_by FOREIGN KEY (created_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_gps_device_mapping_updated_by FOREIGN KEY (updated_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_gps_device_mapping_device CHECK (
        btrim(external_device_id) <> '' AND char_length(external_device_id) <= 128),
    CONSTRAINT ck_gps_device_mapping_name CHECK (
        external_device_name IS NULL OR char_length(external_device_name) <= 160)
);

-- One device per vehicle per connection: two trackers reporting for one truck would draw two trails.
CREATE UNIQUE INDEX uq_gps_device_mapping_vehicle
    ON tms.gps_device_mapping (connection_id, vehicle_id)
    WHERE vehicle_id IS NOT NULL;
CREATE INDEX ix_gps_device_mapping_company ON tms.gps_device_mapping (company_id);

COMMENT ON TABLE tms.gps_device_mapping IS
    'A vendor device mapped to a TMS vehicle, per GPS connection (V85). vehicle_id NULL = seen through '
    'the generic webhook, not mapped yet: its positions are dropped, never stored.';

-- ---------------------------------------------------------------------------
-- 3. Tenant isolation (ADR-005), the carrier boundary (ADR-018) and grants (V50)
-- ---------------------------------------------------------------------------
ALTER TABLE tms.gps_provider_connection ENABLE ROW LEVEL SECURITY;
ALTER TABLE tms.gps_device_mapping ENABLE ROW LEVEL SECURITY;

-- Configuration, edited and removed by an administrator: the full grant.
GRANT SELECT, INSERT, UPDATE, DELETE ON tms.gps_provider_connection TO tms_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON tms.gps_device_mapping TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.gps_provider_connection FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());
CREATE POLICY p_tenant_company_scope ON tms.gps_device_mapping FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- A carrier-portal session never sees a shipper's telematics accounts.
CREATE POLICY p_carrier_scope ON tms.gps_provider_connection AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);
CREATE POLICY p_carrier_scope ON tms.gps_device_mapping AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);

-- ---------------------------------------------------------------------------
-- 4. Audit vocabulary (the whole list, restated)
-- ---------------------------------------------------------------------------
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
    'GPS_PROVIDER_CONNECTION'
));
