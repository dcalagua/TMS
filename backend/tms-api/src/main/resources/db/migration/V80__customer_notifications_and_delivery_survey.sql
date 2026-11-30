-- ============================================================================
-- V80 - Customer notifications and the delivery survey (ADR-032, ADR-029 addendum)
-- ============================================================================
-- Until now the customer tracking link (V74) was shared by a person. This migration lets the office
-- decide which lifecycle facts tell the final customer something, through which channel and in
-- which words, and lets the customer answer with a rating once the order is delivered.
--
--   tms.customer_notification_policy   per company and event: on/off, channel, recipient rule, template
--   tms.order_notification_contact     per order: the consignee's phone for notices, and an opt-out
--   tms.customer_notification          the outbox AND the history: one row per message to one recipient
--   tms.delivery_survey                one rating (1-5) and an optional comment per order/link
--   tms.tracking_link                  may now be issued by the notification worker (no app_user)
--
-- Writes to the outbox happen in the business transaction (ADR-032 decision 3); composition, the
-- tracking link and the send happen in the worker. Nothing tenant-specific is seeded: a company with
-- no policy row sends nothing.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. The policy, per company and event
-- ---------------------------------------------------------------------------
-- Sparse: an event without a row is OFF and shows the built-in Spanish template in the settings
-- screen (CustomerMessageTemplates). Saving a row is the act of switching a notice on.
CREATE TABLE tms.customer_notification_policy (
    id                     uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id             uuid        NOT NULL,
    event_type             text        NOT NULL,
    enabled                boolean     NOT NULL DEFAULT false,
    channel                text        NOT NULL DEFAULT 'WHATSAPP',
    recipient_rule         text        NOT NULL DEFAULT 'ORDER_THEN_DESTINATION',
    -- The body, with {{placeholders}} (ADR-032 decision 5). Rendered by the worker.
    template_body          text        NOT NULL,
    -- The provider's approved template name (WhatsApp Business requires one outside the 24 h
    -- service window). Null sends the rendered body as free text.
    template_key           text,
    include_tracking_link  boolean     NOT NULL DEFAULT true,
    -- ETA_UPDATED only: how far the new estimate must move before the customer is told again.
    eta_threshold_minutes  integer,
    created_at             timestamptz NOT NULL DEFAULT now(),
    updated_at             timestamptz NOT NULL DEFAULT now(),
    created_by             uuid,
    updated_by             uuid,
    version                bigint      NOT NULL DEFAULT 0,

    CONSTRAINT pk_customer_notification_policy PRIMARY KEY (id),
    CONSTRAINT uq_customer_notification_policy_event UNIQUE (company_id, event_type),
    CONSTRAINT fk_customer_notification_policy_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_notification_policy_created_by FOREIGN KEY (created_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_notification_policy_updated_by FOREIGN KEY (updated_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_customer_notification_policy_event CHECK (event_type IN (
        'TRIP_DISPATCHED', 'ETA_UPDATED', 'DRIVER_NEARBY', 'DRIVER_ARRIVED',
        'DELIVERED', 'PARTIALLY_DELIVERED', 'DELIVERY_FAILED')),
    CONSTRAINT ck_customer_notification_policy_channel CHECK (channel IN ('WHATSAPP', 'SMS')),
    CONSTRAINT ck_customer_notification_policy_recipient CHECK (recipient_rule IN (
        'DESTINATION_CONTACT', 'ORDER_CONTACT', 'ORDER_THEN_DESTINATION')),
    CONSTRAINT ck_customer_notification_policy_body CHECK (
        btrim(template_body) <> '' AND char_length(template_body) <= 1000),
    CONSTRAINT ck_customer_notification_policy_template_key CHECK (
        template_key IS NULL OR template_key ~ '^[a-z0-9_]{1,100}$'),
    CONSTRAINT ck_customer_notification_policy_eta_threshold CHECK (
        eta_threshold_minutes IS NULL OR eta_threshold_minutes BETWEEN 5 AND 720)
);

COMMENT ON TABLE tms.customer_notification_policy IS
    'Which lifecycle facts notify the final customer, per company (V80, ADR-032). No row = OFF.';

-- ---------------------------------------------------------------------------
-- 2. The consignee's phone for notices, per order
-- ---------------------------------------------------------------------------
-- The order has no phone of its own and the integration API does not carry one; the destination's
-- contact (V75) is the default recipient. An office user may name the consignee for one order, or
-- record that this customer does not want messages (opt-out wins over every policy).
CREATE TABLE tms.order_notification_contact (
    order_id    uuid        NOT NULL,
    company_id  uuid        NOT NULL,
    phone       text,
    opted_out   boolean     NOT NULL DEFAULT false,
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid,
    version     bigint      NOT NULL DEFAULT 0,

    CONSTRAINT pk_order_notification_contact PRIMARY KEY (order_id),
    CONSTRAINT fk_order_notification_contact_order FOREIGN KEY (order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_notification_contact_updated_by FOREIGN KEY (updated_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_order_notification_contact_phone CHECK (
        phone IS NULL OR (btrim(phone) <> '' AND char_length(phone) <= 40))
);

CREATE INDEX ix_order_notification_contact_company ON tms.order_notification_contact (company_id);

-- ---------------------------------------------------------------------------
-- 3. The outbox and the history, in one table
-- ---------------------------------------------------------------------------
-- A row is written QUEUED in the transaction of the fact it announces (dispatch, arrival, delivery,
-- ETA). The worker claims it with SKIP LOCKED, composes it (recipient, body, tracking link), sends it
-- and leaves it SENT, FAILED (retries exhausted, or a permanent refusal) or SKIPPED (nobody to send
-- to). The row stays: it is what «Avisos enviados» and the order timeline read.
CREATE TABLE tms.customer_notification (
    id                    uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id            uuid        NOT NULL,
    order_id              uuid        NOT NULL,
    trip_id               uuid,
    stop_id               uuid,
    event_type            text        NOT NULL,
    channel               text        NOT NULL,
    status                text        NOT NULL DEFAULT 'QUEUED',
    skip_reason           text,
    -- The address actually used (E.164, normalised) and the masked form every screen shows.
    recipient_address     text,
    recipient_masked      text,
    -- The rendered text with the tracking link left as the literal {{enlace}}: the token is never
    -- stored (ADR-029 T2), it exists only in the message that leaves the system.
    body                  text,
    template_key          text,
    include_tracking_link boolean     NOT NULL DEFAULT false,
    tracking_link_id      uuid,
    -- The facts of the moment, snapshotted so a later re-plan does not rewrite what was said.
    eta_at                timestamptz,
    window_from           timestamptz,
    window_to             timestamptz,
    carrier_id            uuid,
    vehicle_id            uuid,
    provider              text,
    provider_message_id   text,
    attempts              integer     NOT NULL DEFAULT 0,
    next_attempt_at       timestamptz NOT NULL DEFAULT now(),
    last_error            text,
    dedupe_key            text        NOT NULL,
    occurred_at           timestamptz NOT NULL,
    created_at            timestamptz NOT NULL DEFAULT now(),
    sent_at               timestamptz,
    updated_at            timestamptz NOT NULL DEFAULT now(),
    version               bigint      NOT NULL DEFAULT 0,

    CONSTRAINT pk_customer_notification PRIMARY KEY (id),
    -- One message per fact and recipient order: a dispatch retried after a timeout queues once.
    CONSTRAINT uq_customer_notification_dedupe UNIQUE (company_id, dedupe_key),
    CONSTRAINT fk_customer_notification_order FOREIGN KEY (order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_notification_trip FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_notification_stop FOREIGN KEY (stop_id, company_id)
        REFERENCES tms.trip_stop (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_notification_link FOREIGN KEY (tracking_link_id, company_id)
        REFERENCES tms.tracking_link (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT ck_customer_notification_event CHECK (event_type IN (
        'TRIP_DISPATCHED', 'ETA_UPDATED', 'DRIVER_NEARBY', 'DRIVER_ARRIVED',
        'DELIVERED', 'PARTIALLY_DELIVERED', 'DELIVERY_FAILED')),
    CONSTRAINT ck_customer_notification_channel CHECK (channel IN ('WHATSAPP', 'SMS')),
    CONSTRAINT ck_customer_notification_status CHECK (status IN ('QUEUED', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT ck_customer_notification_skip_reason CHECK (
        (status = 'SKIPPED') = (skip_reason IS NOT NULL)),
    CONSTRAINT ck_customer_notification_skip_reason_value CHECK (skip_reason IS NULL OR skip_reason IN (
        'NO_RECIPIENT', 'INVALID_PHONE', 'OPTED_OUT', 'CHANNEL_NOT_SUPPORTED', 'POLICY_DISABLED')),
    CONSTRAINT ck_customer_notification_sent CHECK ((status = 'SENT') = (sent_at IS NOT NULL)),
    CONSTRAINT ck_customer_notification_body CHECK (body IS NULL OR char_length(body) <= 2000),
    CONSTRAINT ck_customer_notification_recipient CHECK (
        recipient_address IS NULL OR char_length(recipient_address) <= 40),
    CONSTRAINT ck_customer_notification_last_error CHECK (last_error IS NULL OR char_length(last_error) <= 500),
    CONSTRAINT ck_customer_notification_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_customer_notification_dedupe_key CHECK (char_length(dedupe_key) BETWEEN 1 AND 200)
);

-- The worker's claim: what is due, oldest first. Partial, so the history does not weigh on it.
CREATE INDEX ix_customer_notification_due ON tms.customer_notification (next_attempt_at)
    WHERE status = 'QUEUED';
-- «Avisos enviados» (newest first per company) and the order timeline.
CREATE INDEX ix_customer_notification_company_created ON tms.customer_notification (company_id, created_at DESC);
CREATE INDEX ix_customer_notification_order ON tms.customer_notification (company_id, order_id, created_at DESC);

COMMENT ON TABLE tms.customer_notification IS
    'Outbox and history of messages to final customers (V80, ADR-032). The tracking link token is never '
    'stored here: body keeps the literal {{enlace}} and tracking_link_id names the link that was sent.';

-- ---------------------------------------------------------------------------
-- 4. The delivery survey
-- ---------------------------------------------------------------------------
-- Written anonymously through the public tracking chain (ADR-029 addendum). One per order - and so
-- one per link - and never edited: a second POST answers with the first.
CREATE TABLE tms.delivery_survey (
    id                uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id        uuid        NOT NULL,
    order_id          uuid        NOT NULL,
    tracking_link_id  uuid        NOT NULL,
    rating            smallint    NOT NULL,
    comment           text,
    created_at        timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT pk_delivery_survey PRIMARY KEY (id),
    CONSTRAINT uq_delivery_survey_order UNIQUE (company_id, order_id),
    CONSTRAINT uq_delivery_survey_link UNIQUE (tracking_link_id),
    CONSTRAINT fk_delivery_survey_order FOREIGN KEY (order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_delivery_survey_link FOREIGN KEY (tracking_link_id, company_id)
        REFERENCES tms.tracking_link (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT ck_delivery_survey_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT ck_delivery_survey_comment CHECK (
        comment IS NULL OR (btrim(comment) <> '' AND char_length(comment) <= 500))
);

CREATE INDEX ix_delivery_survey_company_created ON tms.delivery_survey (company_id, created_at DESC);

COMMENT ON TABLE tms.delivery_survey IS
    'The customer''s rating of a delivery, written through the public tracking link (V80, ADR-029 '
    'addendum). One per order; immutable.';

-- ---------------------------------------------------------------------------
-- 5. A tracking link issued by the notification worker
-- ---------------------------------------------------------------------------
-- The worker creates the link at send time so the raw token lives only in the message (ADR-029 T2).
-- There is no person behind it: created_by is null exactly for those rows, which are told apart by
-- issued_for and do not count towards the office's five-live-links cap (T12).
ALTER TABLE tms.tracking_link ADD COLUMN issued_for text NOT NULL DEFAULT 'OFFICE';
ALTER TABLE tms.tracking_link ALTER COLUMN created_by DROP NOT NULL;
ALTER TABLE tms.tracking_link ADD CONSTRAINT ck_tracking_link_issued_for
    CHECK (issued_for IN ('OFFICE', 'CUSTOMER_NOTIFICATION'));
ALTER TABLE tms.tracking_link ADD CONSTRAINT ck_tracking_link_issuer
    CHECK ((issued_for = 'OFFICE') = (created_by IS NOT NULL));

-- The guard of V74 keeps identity immutable; issued_for is identity too.
CREATE OR REPLACE FUNCTION tms.tracking_link_guard()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'tms.% rows are revoked, never deleted', TG_TABLE_NAME
            USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id
            OR NEW.company_id IS DISTINCT FROM OLD.company_id
            OR NEW.order_id IS DISTINCT FROM OLD.order_id
            OR NEW.token_hash IS DISTINCT FROM OLD.token_hash
            OR NEW.expires_at IS DISTINCT FROM OLD.expires_at
            OR NEW.created_at IS DISTINCT FROM OLD.created_at
            OR NEW.created_by IS DISTINCT FROM OLD.created_by
            OR NEW.issued_for IS DISTINCT FROM OLD.issued_for THEN
        RAISE EXCEPTION 'tms.%: the identity of a tracking link is immutable', TG_TABLE_NAME
            USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF OLD.revoked_at IS NOT NULL AND (
            NEW.revoked_at IS DISTINCT FROM OLD.revoked_at
            OR NEW.revoked_by IS DISTINCT FROM OLD.revoked_by
            OR NEW.revoke_reason IS DISTINCT FROM OLD.revoke_reason) THEN
        RAISE EXCEPTION 'tms.%: a revoked link stays revoked', TG_TABLE_NAME
            USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN NEW;
END;
$$;

-- ---------------------------------------------------------------------------
-- 6. Tenant isolation (ADR-005), the carrier boundary (ADR-018) and least privilege (V50)
-- ---------------------------------------------------------------------------
ALTER TABLE tms.customer_notification_policy ENABLE ROW LEVEL SECURITY;
ALTER TABLE tms.order_notification_contact ENABLE ROW LEVEL SECURITY;
ALTER TABLE tms.customer_notification ENABLE ROW LEVEL SECURITY;
ALTER TABLE tms.delivery_survey ENABLE ROW LEVEL SECURITY;

-- V13's default privileges attach all four verbs at CREATE TABLE; the REVOKEs are what withhold.
-- Nothing here is deleted by the application: a policy is switched off, a message is history, a
-- survey is the customer's word.
REVOKE DELETE ON tms.customer_notification_policy FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.customer_notification_policy TO tms_app;
REVOKE DELETE ON tms.order_notification_contact FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.order_notification_contact TO tms_app;
REVOKE DELETE ON tms.customer_notification FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.customer_notification TO tms_app;
REVOKE UPDATE, DELETE ON tms.delivery_survey FROM tms_app;
GRANT SELECT, INSERT ON tms.delivery_survey TO tms_app;

DO $$
DECLARE
    internal text;
BEGIN
    FOREACH internal IN ARRAY ARRAY['customer_notification_policy', 'order_notification_contact',
                                    'customer_notification', 'delivery_survey']
    LOOP
        EXECUTE format(
            'CREATE POLICY p_tenant_company_scope ON tms.%I FOR ALL TO tms_app
                 USING (company_id = tms.current_company_id())
                 WITH CHECK (company_id = tms.current_company_id())', internal);
    END LOOP;
END
$$;

-- The carrier boundary, command by command. A carrier-portal session (ADR-018, V70) records
-- arrivals and deliveries, and those facts queue customer notices in the same transaction, so a
-- carrier session may READ the shipper's policies (which notices are on - templates, nothing
-- personal) and INSERT into the outbox. It may never read, change or retry a message, read a
-- consignee's phone, or read the surveys.
CREATE POLICY p_carrier_scope_insert ON tms.customer_notification_policy AS RESTRICTIVE
    FOR INSERT TO tms_app WITH CHECK (tms.current_carrier_id() IS NULL);
CREATE POLICY p_carrier_scope_update ON tms.customer_notification_policy AS RESTRICTIVE
    FOR UPDATE TO tms_app USING (tms.current_carrier_id() IS NULL) WITH CHECK (tms.current_carrier_id() IS NULL);

CREATE POLICY p_carrier_scope_select ON tms.customer_notification AS RESTRICTIVE
    FOR SELECT TO tms_app USING (tms.current_carrier_id() IS NULL);
CREATE POLICY p_carrier_scope_update ON tms.customer_notification AS RESTRICTIVE
    FOR UPDATE TO tms_app USING (tms.current_carrier_id() IS NULL) WITH CHECK (tms.current_carrier_id() IS NULL);

CREATE POLICY p_carrier_scope ON tms.order_notification_contact AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);

CREATE POLICY p_carrier_scope ON tms.delivery_survey AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);

-- ---------------------------------------------------------------------------
-- 7. Permissions (V54 shape)
-- ---------------------------------------------------------------------------
-- Two authorities: deciding what the company tells its customers (and retrying a message) is a
-- customer-facing decision; reading what was sent is an operational one.
INSERT INTO tms.permission (resource, action, description) VALUES
    ('notification.customer_policy', 'manage',
     'Configure customer notifications (events, channel, templates), set an order''s notice contact and retry failed messages'),
    ('notification.customer_message', 'read',
     'Read the customer notifications sent and their delivery status');

INSERT INTO tms.role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM tms.role r
CROSS JOIN tms.permission p
WHERE r.code IN ('ORGANIZATION_ADMIN', 'COMPANY_ADMIN')
  AND p.code IN ('notification.customer_policy:manage', 'notification.customer_message:read');

INSERT INTO tms.role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM tms.role r
CROSS JOIN tms.permission p
WHERE r.code IN ('PLANNER', 'VIEWER')
  AND p.code = 'notification.customer_message:read';
