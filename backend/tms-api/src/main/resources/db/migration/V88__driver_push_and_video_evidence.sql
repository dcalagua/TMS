-- ============================================================================
-- V88 - Driver push notifications (ADR-039) and video evidence (ADR-020 / ADR-006 addendum)
-- ============================================================================
-- Two things the driver app needed to stand next to Drivin:
--
-- 1. Push. The office writes in the trip chat, dispatches a trip or re-sequences its stops, and the
--    driver's phone rings without the app being open (Android app plan, phase F5).
--
--      tms.push_device   one row per phone registration: the FCM registration token of an app
--                        install, whose user and carrier, and when it was last seen. The token is
--                        sensitive - it addresses one phone - so it is never returned by the API and
--                        never logged; token_hash (SHA-256) is what idempotency and uniqueness use.
--      tms.driver_push   the outbox AND the history: one row per fact to tell a carrier's drivers.
--                        Written QUEUED in the business transaction (inside a savepoint), resolved
--                        to the carrier's devices and sent by the worker after the commit, so a push
--                        never blocks or fails a business change. The pattern of V80.
--
-- 2. Video as proof of delivery and of an incident.
--
--      tms.delivery_evidence        gains the type VIDEO, with its own ceiling (100 MB hard; the
--                                   application refuses far earlier, 30 MB by default).
--      tms.trip_exception_evidence  a video (or a photo) attached to an incident the carrier reported
--                                   from the portal. Append-only, like delivery_evidence.
--
-- Tenancy: p_tenant_company_scope on every new table (ADR-005). Carrier boundary (ADR-018):
--   push_device             a carrier session sees and writes only its own carrier's devices;
--   driver_push             office-side only - a carrier session can neither read nor queue;
--   trip_exception_evidence defers to tms.trip_exception, which defers to tms.trip (V70).
--
-- No permission is added: the device endpoints use portal.trip:read (every carrier user holds it),
-- incident video uses portal.stop:execute and the office reads it with planning.trip:read.
-- Nothing is backfilled and no tenant data is touched.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. tms.push_device
-- ---------------------------------------------------------------------------
CREATE TABLE tms.push_device (
    id                  uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id          uuid        NOT NULL,
    app_user_id         uuid        NOT NULL,
    -- The carrier the registering session acted for (ADR-018). Pushes go to the devices of the
    -- trip's carrier; a non-carrier registration is kept but never targeted today.
    carrier_id          uuid,
    platform            text        NOT NULL,
    -- The FCM registration token. Sensitive: never in a response, never in a log line.
    registration_token  text        NOT NULL,
    -- SHA-256 (hex) of the token: the idempotency key of a registration.
    token_hash          text        NOT NULL,
    app_version         text,
    last_seen_at        timestamptz NOT NULL DEFAULT now(),
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    -- A device is revoked, never deleted: logout, FCM said the token is dead, or the same token
    -- was registered again by another user of the company (a shared phone).
    revoked_at          timestamptz,
    revoke_reason       text,

    CONSTRAINT pk_push_device PRIMARY KEY (id),
    CONSTRAINT fk_push_device_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_push_device_app_user FOREIGN KEY (app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_push_device_carrier FOREIGN KEY (carrier_id, company_id)
        REFERENCES tms.carrier (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT ck_push_device_platform CHECK (platform IN ('ANDROID', 'WEB')),
    CONSTRAINT ck_push_device_token CHECK (
        btrim(registration_token) <> '' AND char_length(registration_token) <= 4096),
    CONSTRAINT ck_push_device_token_hash CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_push_device_app_version CHECK (app_version IS NULL OR char_length(app_version) <= 40),
    CONSTRAINT ck_push_device_revoke_reason CHECK (revoke_reason IS NULL OR revoke_reason IN (
        'LOGOUT', 'UNREGISTERED', 'REPLACED')),
    CONSTRAINT ck_push_device_revoked CHECK ((revoked_at IS NULL) = (revoke_reason IS NULL))
);

-- One live registration per token and company: registering it again refreshes that row.
CREATE UNIQUE INDEX uq_push_device_live_token ON tms.push_device (company_id, token_hash)
    WHERE revoked_at IS NULL;
-- The worker's fan-out: the live devices of one carrier.
CREATE INDEX ix_push_device_carrier_live ON tms.push_device (company_id, carrier_id)
    WHERE revoked_at IS NULL;

COMMENT ON TABLE tms.push_device IS
    'Phones registered for push notifications (V88, ADR-039). registration_token is sensitive: never '
    'returned by the API, never logged. Revoked, never deleted.';

ALTER TABLE tms.push_device ENABLE ROW LEVEL SECURITY;

REVOKE DELETE ON tms.push_device FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.push_device TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.push_device
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

CREATE POLICY p_carrier_scope ON tms.push_device AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL OR carrier_id = tms.current_carrier_id())
    WITH CHECK (tms.current_carrier_id() IS NULL OR carrier_id = tms.current_carrier_id());

-- ---------------------------------------------------------------------------
-- 2. tms.driver_push - the outbox and the history
-- ---------------------------------------------------------------------------
CREATE TABLE tms.driver_push (
    id                uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id        uuid        NOT NULL,
    carrier_id        uuid        NOT NULL,
    trip_id           uuid        NOT NULL,
    stop_id           uuid,
    event_type        text        NOT NULL,
    -- The Spanish words the phone shows, composed when the fact happened. Nothing personal beyond
    -- what the driver already sees in the portal: a shipment number, a stop, a count.
    title             text        NOT NULL,
    body              text        NOT NULL,
    status            text        NOT NULL DEFAULT 'QUEUED',
    skip_reason       text,
    devices_targeted  integer,
    devices_reached   integer,
    provider          text,
    attempts          integer     NOT NULL DEFAULT 0,
    next_attempt_at   timestamptz NOT NULL DEFAULT now(),
    last_error        text,
    dedupe_key        text        NOT NULL,
    occurred_at       timestamptz NOT NULL,
    created_at        timestamptz NOT NULL DEFAULT now(),
    sent_at           timestamptz,
    updated_at        timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT pk_driver_push PRIMARY KEY (id),
    -- One push per fact: a dispatch retried after a timeout rings once.
    CONSTRAINT uq_driver_push_dedupe UNIQUE (company_id, dedupe_key),
    CONSTRAINT fk_driver_push_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_driver_push_carrier FOREIGN KEY (carrier_id, company_id)
        REFERENCES tms.carrier (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_driver_push_trip FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_driver_push_stop FOREIGN KEY (stop_id, company_id)
        REFERENCES tms.trip_stop (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT ck_driver_push_event CHECK (event_type IN (
        'TRIP_DISPATCHED', 'CHAT_MESSAGE', 'STOPS_RESEQUENCED')),
    CONSTRAINT ck_driver_push_status CHECK (status IN ('QUEUED', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT ck_driver_push_skip_reason CHECK ((status = 'SKIPPED') = (skip_reason IS NOT NULL)),
    CONSTRAINT ck_driver_push_skip_reason_value CHECK (skip_reason IS NULL OR skip_reason IN ('NO_DEVICE')),
    CONSTRAINT ck_driver_push_sent CHECK ((status = 'SENT') = (sent_at IS NOT NULL)),
    CONSTRAINT ck_driver_push_title CHECK (btrim(title) <> '' AND char_length(title) <= 120),
    CONSTRAINT ck_driver_push_body CHECK (btrim(body) <> '' AND char_length(body) <= 500),
    CONSTRAINT ck_driver_push_last_error CHECK (last_error IS NULL OR char_length(last_error) <= 500),
    CONSTRAINT ck_driver_push_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_driver_push_dedupe_key CHECK (char_length(dedupe_key) BETWEEN 1 AND 200)
);

-- The worker's claim: what is due, oldest first. Partial, so the history does not weigh on it.
CREATE INDEX ix_driver_push_due ON tms.driver_push (next_attempt_at) WHERE status = 'QUEUED';
CREATE INDEX ix_driver_push_trip ON tms.driver_push (company_id, trip_id, created_at DESC);

COMMENT ON TABLE tms.driver_push IS
    'Outbox and history of push notifications to a carrier''s drivers (V88, ADR-039). Queued in the '
    'business transaction, sent by the worker after the commit.';

ALTER TABLE tms.driver_push ENABLE ROW LEVEL SECURITY;

REVOKE DELETE ON tms.driver_push FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.driver_push TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.driver_push
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- Every fact that pushes today is the office's (a chat message, a dispatch, a re-sequence); a carrier
-- session has nothing to read or write here.
CREATE POLICY p_carrier_scope ON tms.driver_push AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);

-- ---------------------------------------------------------------------------
-- 3. Video as proof of delivery
-- ---------------------------------------------------------------------------
-- The type list and the size ceiling of V28, re-stated with VIDEO. A photo, a signature and a
-- document keep the 25 MB ceiling; a video may reach 100 MB in the schema - a backstop well above
-- tms.storage.evidence.max-video-size (30 MB by default), which refuses far earlier and readably.
ALTER TABLE tms.delivery_evidence DROP CONSTRAINT ck_delivery_evidence_type;
ALTER TABLE tms.delivery_evidence ADD CONSTRAINT ck_delivery_evidence_type
    CHECK (evidence_type IN ('SIGNATURE', 'PHOTO', 'DOCUMENT', 'VIDEO'));

ALTER TABLE tms.delivery_evidence DROP CONSTRAINT ck_delivery_evidence_size;
ALTER TABLE tms.delivery_evidence ADD CONSTRAINT ck_delivery_evidence_size
    CHECK (size_bytes > 0 AND (size_bytes <= 26214400
        OR (evidence_type = 'VIDEO' AND size_bytes <= 104857600)));

-- ---------------------------------------------------------------------------
-- 4. tms.trip_exception_evidence - a video of the incident
-- ---------------------------------------------------------------------------
CREATE TABLE tms.trip_exception_evidence (
    id                 uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id         uuid        NOT NULL,
    trip_exception_id  uuid        NOT NULL,
    evidence_type      text        NOT NULL,
    storage_key        text        NOT NULL,
    content_type       text        NOT NULL,
    size_bytes         bigint      NOT NULL,
    checksum_sha256    text        NOT NULL,
    original_filename  text,
    uploaded_at        timestamptz NOT NULL DEFAULT now(),
    uploaded_by        uuid        NOT NULL,

    CONSTRAINT pk_trip_exception_evidence PRIMARY KEY (id),
    CONSTRAINT uq_trip_exception_evidence_company_key UNIQUE (company_id, storage_key),
    CONSTRAINT fk_trip_exception_evidence_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_exception_evidence_exception FOREIGN KEY (trip_exception_id, company_id)
        REFERENCES tms.trip_exception (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_exception_evidence_uploaded_by FOREIGN KEY (uploaded_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_trip_exception_evidence_type CHECK (evidence_type IN ('PHOTO', 'VIDEO')),
    CONSTRAINT ck_trip_exception_evidence_size CHECK (size_bytes > 0 AND size_bytes <= 104857600),
    CONSTRAINT ck_trip_exception_evidence_checksum CHECK (checksum_sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_trip_exception_evidence_key CHECK (
        btrim(storage_key) <> '' AND char_length(storage_key) <= 512),
    CONSTRAINT ck_trip_exception_evidence_content_type CHECK (
        btrim(content_type) <> '' AND char_length(content_type) <= 120),
    CONSTRAINT ck_trip_exception_evidence_filename CHECK (
        original_filename IS NULL OR (btrim(original_filename) <> '' AND char_length(original_filename) <= 255))
);

CREATE INDEX ix_trip_exception_evidence_exception
    ON tms.trip_exception_evidence (company_id, trip_exception_id);

COMMENT ON TABLE tms.trip_exception_evidence IS
    'A video (or photo) attached to a trip incident from the carrier portal (V88). Bytes live behind '
    'EvidenceStoragePort (ADR-006/ADR-020); no URL, no content. Append-only.';

ALTER TABLE tms.trip_exception_evidence ENABLE ROW LEVEL SECURITY;

REVOKE UPDATE, DELETE ON tms.trip_exception_evidence FROM tms_app;
GRANT SELECT, INSERT ON tms.trip_exception_evidence TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.trip_exception_evidence
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- Defers to tms.trip_exception, whose own carrier policy (V70) defers to tms.trip.
CREATE POLICY p_carrier_scope ON tms.trip_exception_evidence AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL
           OR EXISTS (SELECT 1 FROM tms.trip_exception e WHERE e.id = trip_exception_id))
    WITH CHECK (tms.current_carrier_id() IS NULL
           OR EXISTS (SELECT 1 FROM tms.trip_exception e WHERE e.id = trip_exception_id));
