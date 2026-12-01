-- ============================================================================
-- V77 - AI assistance core (ADR-035)
-- ============================================================================
-- The schema half of the AI assistance port. The application half lives in
-- com.ebim.tms.intelligence; the rules it is held to are ADR-035's:
--
--   * deterministic rules decide every finding, the model only narrates or explains;
--   * the model is given no tools and changes nothing - a person confirms any action;
--   * AI is off unless BOTH the installation (tms.ai.enabled) and the company say yes;
--   * every call is metered per company, and a daily token budget per company is enforced
--     from the ledger below.
--
-- 1. tms.company_settings.ai_enabled - the per-company switch, false by default. A company that
--    never touched it has no AI, which is the safe reading of a missing decision.
-- 2. tms.ai_usage - the usage ledger: one row per model call (or refused call), with the tokens
--    the provider reported. It holds NO prompt and NO response text, by design: the ledger is for
--    cost and for "who used what, when", and a column with model output in it would be a second
--    copy of tenant data with none of the source's rules.
-- 3. Two permissions: intelligence.copilot:read and intelligence.settings:manage.
--
-- Nothing is backfilled and no tenant data is touched.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. The per-company switch
-- ---------------------------------------------------------------------------
ALTER TABLE tms.company_settings
    ADD COLUMN ai_enabled boolean NOT NULL DEFAULT false;

COMMENT ON COLUMN tms.company_settings.ai_enabled IS
    'Whether this company uses AI assistance (V77, ADR-035). Effective only when the installation '
    'also enables it (tms.ai.enabled). Off by default; changed with intelligence.settings:manage.';

-- ---------------------------------------------------------------------------
-- 2. The usage ledger
-- ---------------------------------------------------------------------------
CREATE TABLE tms.ai_usage (
    id             uuid        NOT NULL DEFAULT gen_random_uuid(),
    company_id     uuid        NOT NULL,
    -- What asked: CONTROL_TOWER_BRIEFING, SETTLEMENT_DISCREPANCY_EXPLANATION, ... A code and not an
    -- enum constraint, because every AI feature added later would otherwise have to restate it.
    feature        text        NOT NULL,
    model          text        NOT NULL,
    input_tokens   bigint      NOT NULL DEFAULT 0,
    output_tokens  bigint      NOT NULL DEFAULT 0,
    -- OK, REFUSED, CUT_OFF (stopped at max_tokens), FAILED, BUDGET_EXHAUSTED.
    outcome        text        NOT NULL,
    -- Who asked. Nullable: a scheduled job may one day ask on nobody's behalf.
    app_user_id    uuid,
    duration_ms    integer,
    created_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_ai_usage PRIMARY KEY (id),
    CONSTRAINT fk_ai_usage_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ai_usage_app_user FOREIGN KEY (app_user_id)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_ai_usage_feature CHECK (feature ~ '^[A-Z][A-Z0-9_]{1,63}$'),
    CONSTRAINT ck_ai_usage_model_not_blank CHECK (btrim(model) <> '' AND length(model) <= 100),
    CONSTRAINT ck_ai_usage_outcome CHECK (outcome IN (
        'OK', 'REFUSED', 'CUT_OFF', 'FAILED', 'BUDGET_EXHAUSTED')),
    CONSTRAINT ck_ai_usage_tokens CHECK (input_tokens >= 0 AND output_tokens >= 0),
    CONSTRAINT ck_ai_usage_duration CHECK (duration_ms IS NULL OR duration_ms >= 0)
);

-- The budget check reads "this company, since 00:00 UTC" on every call.
CREATE INDEX ix_ai_usage_company_created ON tms.ai_usage (company_id, created_at);

COMMENT ON TABLE tms.ai_usage IS
    'One row per AI model call (V77, ADR-035): tokens reported by the provider, outcome and feature. '
    'Never the prompt or the response. Read for the daily per-company token budget and for metering.';

-- ---------------------------------------------------------------------------
-- 3. Tenant isolation (ADR-005), the carrier boundary (ADR-018) and least privilege (V50)
-- ---------------------------------------------------------------------------
ALTER TABLE tms.ai_usage ENABLE ROW LEVEL SECURITY;

-- The ledger is append-only: V13's default privileges attach all four verbs, the REVOKE withholds.
REVOKE UPDATE, DELETE ON tms.ai_usage FROM tms_app;
GRANT SELECT, INSERT ON tms.ai_usage TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.ai_usage
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- A carrier-portal transaction has no AI feature and sees none of the shipper's metering.
CREATE POLICY p_carrier_scope ON tms.ai_usage AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);

-- ---------------------------------------------------------------------------
-- 4. Permissions (V54 shape)
-- ---------------------------------------------------------------------------
INSERT INTO tms.permission (resource, action, description) VALUES
    ('intelligence.copilot', 'read',
     'Read AI-assisted briefings and explanations (deterministic findings plus model narration)'),
    ('intelligence.settings', 'manage',
     'Turn AI assistance on or off for the company and see its daily usage');

-- Reading the copilot is for the office roles that already read the control tower. The narration
-- adds words to facts those roles can already see; it opens no data of its own.
INSERT INTO tms.role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM tms.role r
CROSS JOIN tms.permission p
WHERE r.code IN ('ORGANIZATION_ADMIN', 'COMPANY_ADMIN', 'PLANNER', 'VIEWER')
  AND p.code = 'intelligence.copilot:read';

-- Turning AI on sends company facts to an external model provider and spends money: an
-- administrator's decision.
INSERT INTO tms.role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM tms.role r
CROSS JOIN tms.permission p
WHERE r.code IN ('ORGANIZATION_ADMIN', 'COMPANY_ADMIN')
  AND p.code = 'intelligence.settings:manage';
