-- ============================================================================
-- V86 - Customer notices by email, several channels per event, and the tracking widget
-- ============================================================================
-- Two competitors' features the product lacked (ADR-032 addendum, ADR-029 addendum 2):
--
--   1. EMAIL as a customer notification channel, sent through EBIM MailHub (ADR-031): an address
--      on the destination (tms.location.contact_email) and on the order's notice contact
--      (tms.order_notification_contact.contact_email), the EMAIL channel value, and a policy that
--      may name several channels for one event (WhatsApp AND email, say).
--   2. The embeddable tracking widget: a shipper puts a snippet on its own website; its customer
--      types the order number and the last four digits of the consignee's phone and sees the same
--      minimal projection as a tracking link. Per company: a public widget key, the origins that
--      may embed it, a colour (tms.tracking_widget); per order: the brute-force brake
--      (tms.tracking_widget_lockout); and a tracking link may now be issued by the widget.
--
-- Nothing is seeded and no tenant data is changed: the only UPDATE fills the new channels column of
-- existing policies from the channel they already have.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. Email addresses for notices
-- ---------------------------------------------------------------------------
-- V75 conventions for the contact columns: nullable, bounded. The format check is deliberately
-- loose (something@something.tld, no spaces): the application normalises and checks again, and a
-- stricter regular expression in SQL only rejects real addresses.
ALTER TABLE tms.location ADD COLUMN contact_email text;
ALTER TABLE tms.location
    ADD CONSTRAINT ck_location_contact_email_length
        CHECK (contact_email IS NULL OR char_length(contact_email) <= 254),
    ADD CONSTRAINT ck_location_contact_email_format
        CHECK (contact_email IS NULL OR contact_email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$');

COMMENT ON COLUMN tms.location.contact_email IS
    'Where the receiver at this place gets customer notices by email (V86, ADR-032 addendum). '
    'Office-maintained: the integration API neither sends nor clears it.';

ALTER TABLE tms.order_notification_contact ADD COLUMN contact_email text;
ALTER TABLE tms.order_notification_contact
    ADD CONSTRAINT ck_order_notification_contact_email_length
        CHECK (contact_email IS NULL OR char_length(contact_email) <= 254),
    ADD CONSTRAINT ck_order_notification_contact_email_format
        CHECK (contact_email IS NULL OR contact_email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$');

-- ---------------------------------------------------------------------------
-- 2. EMAIL, and several channels per event
-- ---------------------------------------------------------------------------
-- The V80 policy had one channel. It keeps the column - the first of the list, so every reader of
-- V80's shape still reads a valid value - and gains the list. The worker queues one message per
-- channel of the list.
ALTER TABLE tms.customer_notification_policy DROP CONSTRAINT ck_customer_notification_policy_channel;
ALTER TABLE tms.customer_notification_policy ADD CONSTRAINT ck_customer_notification_policy_channel
    CHECK (channel IN ('WHATSAPP', 'SMS', 'EMAIL'));

ALTER TABLE tms.customer_notification_policy ADD COLUMN channels text[];
UPDATE tms.customer_notification_policy SET channels = ARRAY[channel];
ALTER TABLE tms.customer_notification_policy ALTER COLUMN channels SET NOT NULL;
ALTER TABLE tms.customer_notification_policy ALTER COLUMN channels SET DEFAULT ARRAY['WHATSAPP']::text[];
ALTER TABLE tms.customer_notification_policy ADD CONSTRAINT ck_customer_notification_policy_channels
    CHECK (cardinality(channels) BETWEEN 1 AND 3
        AND channels <@ ARRAY['WHATSAPP', 'SMS', 'EMAIL']::text[]
        AND channel = channels[1]);

COMMENT ON COLUMN tms.customer_notification_policy.channels IS
    'Every channel the notice goes through (V86); channel is the first of them, kept for V80 readers.';

-- A message is one channel to one recipient; an email address is longer than a phone.
ALTER TABLE tms.customer_notification DROP CONSTRAINT ck_customer_notification_channel;
ALTER TABLE tms.customer_notification ADD CONSTRAINT ck_customer_notification_channel
    CHECK (channel IN ('WHATSAPP', 'SMS', 'EMAIL'));
ALTER TABLE tms.customer_notification DROP CONSTRAINT ck_customer_notification_recipient;
ALTER TABLE tms.customer_notification ADD CONSTRAINT ck_customer_notification_recipient
    CHECK (recipient_address IS NULL OR char_length(recipient_address) <= 254);
ALTER TABLE tms.customer_notification DROP CONSTRAINT ck_customer_notification_skip_reason_value;
ALTER TABLE tms.customer_notification ADD CONSTRAINT ck_customer_notification_skip_reason_value
    CHECK (skip_reason IS NULL OR skip_reason IN (
        'NO_RECIPIENT', 'INVALID_PHONE', 'INVALID_EMAIL', 'OPTED_OUT', 'CHANNEL_NOT_SUPPORTED',
        'POLICY_DISABLED'));

-- ---------------------------------------------------------------------------
-- 3. A tracking link issued by the widget
-- ---------------------------------------------------------------------------
-- A successful widget lookup hands the browser a short-lived link (minutes, not days) to the same
-- projection as /t/<token>. No person is behind it: created_by stays null, as for the notification
-- worker's links, and ck_tracking_link_issuer (V80) keeps holding unchanged.
ALTER TABLE tms.tracking_link DROP CONSTRAINT ck_tracking_link_issued_for;
ALTER TABLE tms.tracking_link ADD CONSTRAINT ck_tracking_link_issued_for
    CHECK (issued_for IN ('OFFICE', 'CUSTOMER_NOTIFICATION', 'WIDGET'));

-- The widget finds an order by the number the customer holds: TMS's own order_number (unique,
-- indexed by V10) or the shipper's external reference, which V10 indexes only behind
-- external_source. Partial, so orders without a reference cost nothing.
CREATE INDEX ix_transport_order_company_external_reference
    ON tms.transport_order (company_id, external_reference)
    WHERE external_reference IS NOT NULL;

-- ---------------------------------------------------------------------------
-- 4. The widget, one per company
-- ---------------------------------------------------------------------------
-- widget_key is a PUBLIC identifier - it is printed in the snippet on the shipper's website - and
-- never a credential: what protects an order is the verification value the customer types. The
-- allowed origins say where the widget may be embedded; they are not a security boundary (any
-- client can claim any origin) and are enforced as a courtesy to the shipper (ADR-029 addendum 2).
CREATE TABLE tms.tracking_widget (
    id               uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id       uuid        NOT NULL,
    widget_key       text        NOT NULL,
    enabled          boolean     NOT NULL DEFAULT false,
    allowed_origins  text[]      NOT NULL DEFAULT ARRAY[]::text[],
    theme_color      text        NOT NULL DEFAULT '#1565C0',
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    created_by       uuid,
    updated_by       uuid,
    version          bigint      NOT NULL DEFAULT 0,

    CONSTRAINT pk_tracking_widget PRIMARY KEY (id),
    CONSTRAINT uq_tracking_widget_company UNIQUE (company_id),
    CONSTRAINT uq_tracking_widget_key UNIQUE (widget_key),
    CONSTRAINT fk_tracking_widget_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_tracking_widget_created_by FOREIGN KEY (created_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_tracking_widget_updated_by FOREIGN KEY (updated_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_tracking_widget_key CHECK (widget_key ~ '^wk_[A-Za-z0-9]{24}$'),
    CONSTRAINT ck_tracking_widget_origins CHECK (cardinality(allowed_origins) <= 20),
    CONSTRAINT ck_tracking_widget_theme_color CHECK (theme_color ~ '^#[0-9A-Fa-f]{6}$')
);

COMMENT ON TABLE tms.tracking_widget IS
    'The embeddable tracking widget of a company (V86, ADR-029 addendum 2). widget_key is public.';

-- ---------------------------------------------------------------------------
-- 5. The brute-force brake, per order
-- ---------------------------------------------------------------------------
-- Four digits are ten thousand guesses. The per-address limits stop one client; this stops many:
-- after a few wrong values for one order inside the window, that order answers no widget lookup at
-- all until locked_until, whatever is typed. A row exists only for an order somebody guessed wrong.
CREATE TABLE tms.tracking_widget_lockout (
    order_id           uuid        NOT NULL,
    company_id         uuid        NOT NULL,
    misses             integer     NOT NULL DEFAULT 0,
    window_started_at  timestamptz NOT NULL,
    locked_until       timestamptz,
    updated_at         timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT pk_tracking_widget_lockout PRIMARY KEY (order_id),
    CONSTRAINT fk_tracking_widget_lockout_order FOREIGN KEY (order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT ck_tracking_widget_lockout_misses CHECK (misses >= 0)
);

CREATE INDEX ix_tracking_widget_lockout_company ON tms.tracking_widget_lockout (company_id);

COMMENT ON TABLE tms.tracking_widget_lockout IS
    'Wrong verification values per order through the tracking widget, and the lock they cause (V86).';

-- ---------------------------------------------------------------------------
-- 6. Tenant isolation (ADR-005), the carrier boundary (ADR-018) and least privilege (V50)
-- ---------------------------------------------------------------------------
ALTER TABLE tms.tracking_widget ENABLE ROW LEVEL SECURITY;
ALTER TABLE tms.tracking_widget_lockout ENABLE ROW LEVEL SECURITY;

-- A widget is switched off, never deleted (its key may still be printed on a website); a lockout
-- row is reset by the next success, never deleted.
REVOKE DELETE ON tms.tracking_widget FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.tracking_widget TO tms_app;
REVOKE DELETE ON tms.tracking_widget_lockout FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.tracking_widget_lockout TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.tracking_widget FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());
CREATE POLICY p_tenant_company_scope ON tms.tracking_widget_lockout FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- A carrier session has nothing to do with either.
CREATE POLICY p_carrier_scope ON tms.tracking_widget AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);
CREATE POLICY p_carrier_scope ON tms.tracking_widget_lockout AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);
