-- ============================================================================
-- V82 - Driver app parity: trip chat, load check and field location proposals (ADR-018 addendum)
-- ============================================================================
-- The carrier portal (V57, V70) already works stops, deliveries with photos and signature,
-- incidents and documents, offline. Three things a driver does from the cab were still missing:
--
-- 1. tms.trip_message - a chat between the carrier on the trip and the office, per trip. Text up to
--    1000 characters and an optional photo (ADR-006/ADR-020 store, never a URL). Read markers per
--    side: the office reads what the carrier wrote, and the reverse. Idempotent by its own key.
-- 2. tms.trip_load_check (+ _line) - the driver confirms what was loaded before the first stop, with
--    the discrepancies per order line (MISSING / EXTRA / DAMAGED, with a reason) and an optional
--    photo of the loaded truck. A check, not a dispatch: it moves no trip and no order (ADR-009,
--    ADR-013 - the warehouse dispatch stays the dispatch source). Discrepancies open a trip
--    exception of the new type LOAD_DISCREPANCY, which raises the office's EXCEPTION_OPENED bell.
--    tms.company_settings.load_check_mode: OFF / OPTIONAL (default) / REQUIRED. REQUIRED refuses
--    the portal's first stop action until the check exists; the office is never blocked.
-- 3. tms.location_position_proposal - "the customer is really here": the phone's position and
--    accuracy at a stop, kept as a PROPOSAL. Only an office user with masterdata.location:manage
--    applies it to tms.location; nothing a driver sends moves a master record by itself.
--
-- 4. Two catalogue values: notification type TRIP_MESSAGE_RECEIVED and exception type
--    LOAD_DISCREPANCY. The CHECK constraints are extended from their CURRENT definition rather than
--    re-typed, so a value added by a sibling migration of this release (V77-V81) is kept.
--
-- Tenancy: p_tenant_company_scope on every table (ADR-005). Carrier boundary: RESTRICTIVE
-- p_carrier_scope deferring to tms.trip (V57/V70 pattern), so a carrier session reads and writes
-- only rows of its own carrier's trips. No new permission: the portal uses portal.trip:read and
-- portal.stop:execute; the office planning.trip:read|execute, masterdata.location:read|manage and
-- iam.company:manage for the setting.
--
-- Nothing is backfilled and no tenant data is touched.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. The load check mode, per company
-- ---------------------------------------------------------------------------
ALTER TABLE tms.company_settings
    ADD COLUMN load_check_mode text NOT NULL DEFAULT 'OPTIONAL';

ALTER TABLE tms.company_settings ADD CONSTRAINT ck_company_settings_load_check_mode
    CHECK (load_check_mode IN ('OFF', 'OPTIONAL', 'REQUIRED'));

COMMENT ON COLUMN tms.company_settings.load_check_mode IS
    'Driver load check before the first stop (V82): OFF (not offered), OPTIONAL (offered, default) or '
    'REQUIRED (the portal refuses the first stop action until the check exists). Never blocks the office.';

-- ---------------------------------------------------------------------------
-- 2. Catalogue values, appended to the current definition
-- ---------------------------------------------------------------------------
-- pg_get_constraintdef renders "CHECK ((col = ANY (ARRAY['A'::text, ...])))"; the new value is put
-- at the head of the array. Idempotent: a definition already naming the value is left alone.
DO $$
DECLARE
    definition text;
BEGIN
    SELECT pg_get_constraintdef(oid) INTO definition
      FROM pg_constraint
     WHERE conname = 'ck_notification_type' AND conrelid = 'tms.notification'::regclass;
    IF position('''TRIP_MESSAGE_RECEIVED''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''TRIP_MESSAGE_RECEIVED''::text, ');
        EXECUTE 'ALTER TABLE tms.notification DROP CONSTRAINT ck_notification_type';
        EXECUTE 'ALTER TABLE tms.notification ADD CONSTRAINT ck_notification_type ' || definition;
    END IF;

    SELECT pg_get_constraintdef(oid) INTO definition
      FROM pg_constraint
     WHERE conname = 'ck_trip_exception_type' AND conrelid = 'tms.trip_exception'::regclass;
    IF position('''LOAD_DISCREPANCY''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''LOAD_DISCREPANCY''::text, ');
        EXECUTE 'ALTER TABLE tms.trip_exception DROP CONSTRAINT ck_trip_exception_type';
        EXECUTE 'ALTER TABLE tms.trip_exception ADD CONSTRAINT ck_trip_exception_type ' || definition;
    END IF;
END
$$;

-- ---------------------------------------------------------------------------
-- 3. tms.trip_message - the trip chat
-- ---------------------------------------------------------------------------
CREATE TABLE tms.trip_message (
    id                  uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id          uuid        NOT NULL,
    trip_id             uuid        NOT NULL,
    author_app_user_id  uuid        NOT NULL,
    -- Which side wrote it. CARRIER: a carrier user from the portal; OFFICE: anyone else.
    author_side         text        NOT NULL,
    body                text,
    photo_storage_key   text,
    photo_content_type  text,
    photo_size_bytes    bigint,
    photo_checksum      text,
    -- When the phone's user pressed «Enviar» (an offline message keeps its own time).
    sent_at             timestamptz NOT NULL,
    -- The other side's read marker: the office reads the carrier's messages and the reverse.
    read_at             timestamptz,
    idempotency_key     text        NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_trip_message PRIMARY KEY (id),
    CONSTRAINT uq_trip_message_key UNIQUE (company_id, author_app_user_id, idempotency_key),
    CONSTRAINT fk_trip_message_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_message_trip_company FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_message_author FOREIGN KEY (author_app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_trip_message_side CHECK (author_side IN ('CARRIER', 'OFFICE')),
    CONSTRAINT ck_trip_message_body_length CHECK (body IS NULL OR char_length(body) <= 1000),
    CONSTRAINT ck_trip_message_body_not_blank CHECK (body IS NULL OR btrim(body) <> ''),
    CONSTRAINT ck_trip_message_has_content CHECK (body IS NOT NULL OR photo_storage_key IS NOT NULL),
    CONSTRAINT ck_trip_message_photo_complete CHECK (
        (photo_storage_key IS NULL) = (photo_content_type IS NULL)
        AND (photo_storage_key IS NULL) = (photo_size_bytes IS NULL)),
    CONSTRAINT ck_trip_message_key_length CHECK (char_length(idempotency_key) BETWEEN 1 AND 128)
);

CREATE INDEX ix_trip_message_trip ON tms.trip_message (company_id, trip_id, created_at);
-- The office's unread badge: carrier messages nobody in the office has read yet.
CREATE INDEX ix_trip_message_unread_office ON tms.trip_message (company_id, trip_id)
    WHERE author_side = 'CARRIER' AND read_at IS NULL;

COMMENT ON TABLE tms.trip_message IS
    'Chat between the carrier on a trip and the office (V82). Written once; only read_at changes.';

ALTER TABLE tms.trip_message ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT ON tms.trip_message TO tms_app;
REVOKE UPDATE, DELETE ON tms.trip_message FROM tms_app;
GRANT UPDATE (read_at) ON tms.trip_message TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.trip_message
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

CREATE POLICY p_carrier_scope ON tms.trip_message AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id))
    WITH CHECK (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id));

-- ---------------------------------------------------------------------------
-- 4. tms.trip_load_check and its discrepancy lines
-- ---------------------------------------------------------------------------
CREATE TABLE tms.trip_load_check (
    id                     uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id             uuid        NOT NULL,
    trip_id                uuid        NOT NULL,
    checked_by_app_user_id uuid        NOT NULL,
    -- CONFIRMED: everything as planned. WITH_DISCREPANCIES: at least one line below.
    outcome                text        NOT NULL,
    notes                  text,
    photo_storage_key      text,
    photo_content_type     text,
    photo_size_bytes       bigint,
    photo_checksum         text,
    -- When the driver confirmed, on the phone's clock (offline-safe).
    checked_at             timestamptz NOT NULL,
    -- The LOAD_DISCREPANCY exception this check opened, when it had discrepancies.
    trip_exception_id      uuid,
    idempotency_key        text        NOT NULL,
    created_at             timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_trip_load_check PRIMARY KEY (id),
    CONSTRAINT uq_trip_load_check_id_company UNIQUE (id, company_id),
    -- One check per trip: the first is the record. A correction is an incident or a chat message.
    CONSTRAINT uq_trip_load_check_trip UNIQUE (company_id, trip_id),
    CONSTRAINT uq_trip_load_check_key UNIQUE (company_id, checked_by_app_user_id, idempotency_key),
    CONSTRAINT fk_trip_load_check_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_load_check_trip_company FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_load_check_user FOREIGN KEY (checked_by_app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_load_check_exception FOREIGN KEY (trip_exception_id)
        REFERENCES tms.trip_exception (id) ON DELETE RESTRICT,
    CONSTRAINT ck_trip_load_check_outcome CHECK (outcome IN ('CONFIRMED', 'WITH_DISCREPANCIES')),
    CONSTRAINT ck_trip_load_check_notes CHECK (
        notes IS NULL OR (btrim(notes) <> '' AND char_length(notes) <= 1000)),
    CONSTRAINT ck_trip_load_check_photo_complete CHECK (
        (photo_storage_key IS NULL) = (photo_content_type IS NULL)
        AND (photo_storage_key IS NULL) = (photo_size_bytes IS NULL)),
    CONSTRAINT ck_trip_load_check_key_length CHECK (char_length(idempotency_key) BETWEEN 1 AND 128)
);

COMMENT ON TABLE tms.trip_load_check IS
    'The driver''s confirmation of the load before the first stop (V82). A check, not a dispatch: it '
    'moves no trip and no order. Written once.';

CREATE TABLE tms.trip_load_check_line (
    id                 uuid          NOT NULL DEFAULT gen_random_uuid(),
    company_id         uuid          NOT NULL,
    load_check_id      uuid          NOT NULL,
    order_id           uuid          NOT NULL,
    -- The product, when the order travels whole and its lines are known; else the whole order.
    order_line_id      uuid,
    kind               text          NOT NULL,
    quantity           numeric(14,3),
    reason             text          NOT NULL,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_trip_load_check_line PRIMARY KEY (id),
    CONSTRAINT fk_trip_load_check_line_check FOREIGN KEY (load_check_id, company_id)
        REFERENCES tms.trip_load_check (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_load_check_line_order FOREIGN KEY (order_id, company_id)
        REFERENCES tms.transport_order (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_load_check_line_order_line FOREIGN KEY (order_line_id)
        REFERENCES tms.transport_order_line (id) ON DELETE RESTRICT,
    CONSTRAINT ck_trip_load_check_line_kind CHECK (kind IN ('MISSING', 'EXTRA', 'DAMAGED')),
    CONSTRAINT ck_trip_load_check_line_quantity CHECK (quantity IS NULL OR quantity > 0),
    CONSTRAINT ck_trip_load_check_line_reason CHECK (btrim(reason) <> '' AND char_length(reason) <= 300)
);

CREATE INDEX ix_trip_load_check_line_check ON tms.trip_load_check_line (load_check_id);

COMMENT ON TABLE tms.trip_load_check_line IS
    'One discrepancy of a load check (V82): an order (or one of its products) missing, extra or damaged.';

ALTER TABLE tms.trip_load_check ENABLE ROW LEVEL SECURITY;
ALTER TABLE tms.trip_load_check_line ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT ON tms.trip_load_check TO tms_app;
REVOKE UPDATE, DELETE ON tms.trip_load_check FROM tms_app;
GRANT SELECT, INSERT ON tms.trip_load_check_line TO tms_app;
REVOKE UPDATE, DELETE ON tms.trip_load_check_line FROM tms_app;

CREATE POLICY p_tenant_company_scope ON tms.trip_load_check
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

CREATE POLICY p_tenant_company_scope ON tms.trip_load_check_line
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

CREATE POLICY p_carrier_scope ON tms.trip_load_check AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id))
    WITH CHECK (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id));

CREATE POLICY p_carrier_scope ON tms.trip_load_check_line AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL
           OR EXISTS (SELECT 1 FROM tms.trip_load_check c WHERE c.id = load_check_id))
    WITH CHECK (tms.current_carrier_id() IS NULL
           OR EXISTS (SELECT 1 FROM tms.trip_load_check c WHERE c.id = load_check_id));

-- ---------------------------------------------------------------------------
-- 5. tms.location_position_proposal - "the customer is really here"
-- ---------------------------------------------------------------------------
CREATE TABLE tms.location_position_proposal (
    id                     uuid         NOT NULL DEFAULT gen_random_uuid(),
    company_id             uuid         NOT NULL,
    location_id            uuid         NOT NULL,
    trip_id                uuid         NOT NULL,
    trip_stop_id           uuid         NOT NULL,
    proposed_by_app_user_id uuid        NOT NULL,
    latitude               numeric(9,6) NOT NULL,
    longitude              numeric(9,6) NOT NULL,
    -- The phone's own estimate of its error, in metres, when the browser gave one.
    accuracy_m             numeric(8,1),
    -- Where the master said the place was when the driver proposed, for the office's comparison.
    previous_latitude      numeric(9,6),
    previous_longitude     numeric(9,6),
    note                   text,
    captured_at            timestamptz  NOT NULL,
    status                 text         NOT NULL DEFAULT 'PENDING',
    reviewed_by_app_user_id uuid,
    reviewed_at            timestamptz,
    review_note            text,
    idempotency_key        text         NOT NULL,
    created_at             timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_location_position_proposal PRIMARY KEY (id),
    CONSTRAINT uq_location_position_proposal_key UNIQUE (company_id, proposed_by_app_user_id, idempotency_key),
    CONSTRAINT fk_location_position_proposal_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_location_position_proposal_location FOREIGN KEY (location_id, company_id)
        REFERENCES tms.location (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_location_position_proposal_trip FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_location_position_proposal_stop FOREIGN KEY (trip_stop_id, company_id)
        REFERENCES tms.trip_stop (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_location_position_proposal_proposer FOREIGN KEY (proposed_by_app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_location_position_proposal_reviewer FOREIGN KEY (reviewed_by_app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_location_position_proposal_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_location_position_proposal_longitude CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT ck_location_position_proposal_accuracy CHECK (accuracy_m IS NULL OR accuracy_m >= 0),
    CONSTRAINT ck_location_position_proposal_previous_pair CHECK (
        (previous_latitude IS NULL) = (previous_longitude IS NULL)),
    CONSTRAINT ck_location_position_proposal_note CHECK (
        note IS NULL OR (btrim(note) <> '' AND char_length(note) <= 500)),
    CONSTRAINT ck_location_position_proposal_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_location_position_proposal_review CHECK (
        (status = 'PENDING') = (reviewed_at IS NULL)
        AND (reviewed_at IS NULL) = (reviewed_by_app_user_id IS NULL)),
    CONSTRAINT ck_location_position_proposal_review_note CHECK (
        review_note IS NULL OR (btrim(review_note) <> '' AND char_length(review_note) <= 500)),
    CONSTRAINT ck_location_position_proposal_key_length CHECK (char_length(idempotency_key) BETWEEN 1 AND 128)
);

CREATE INDEX ix_location_position_proposal_pending ON tms.location_position_proposal (company_id, created_at)
    WHERE status = 'PENDING';
CREATE INDEX ix_location_position_proposal_location ON tms.location_position_proposal (company_id, location_id);

COMMENT ON TABLE tms.location_position_proposal IS
    'A driver''s proposed position for a customer location (V82). Informs the office; only an approval '
    'by masterdata.location:manage changes tms.location. Reviewed once, never deleted.';

ALTER TABLE tms.location_position_proposal ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE ON tms.location_position_proposal TO tms_app;
REVOKE DELETE ON tms.location_position_proposal FROM tms_app;

CREATE POLICY p_tenant_company_scope ON tms.location_position_proposal
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

CREATE POLICY p_carrier_scope ON tms.location_position_proposal AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id))
    WITH CHECK (tms.current_carrier_id() IS NULL OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id));
