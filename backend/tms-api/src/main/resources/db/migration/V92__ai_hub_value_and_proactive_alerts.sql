-- ============================================================================
-- V92 - AI hub: value assumptions and proactive AI alerts (ADR-035 addendum "AI hub")
-- ============================================================================
-- Numbered V92 because V90 and V91 are reserved by parallel branches; the integrator renumbers
-- to the next free version when the branches meet (Flyway accepts the gap; only the textual
-- contiguity guard in MigrationConventionTest notices it on this branch alone).
--
-- 1. tms.company_settings.ai_value_assumptions - the company's own assumptions behind the
--    «Valor generado» page: cost per km, minutes saved per optimised trip / AI-read document /
--    AI order reading, hourly labour cost, a fallback emission factor and the AI token price.
--    JSON on the settings row, like the AI switch of V77 sits on it: one small object per company,
--    read and written only by com.ebim.tms.intelligence, with no business rule reading it back.
--    NULL = the documented defaults. Every number the page derives from it is labelled an
--    assumption on screen; the measured figures (km before/after, rejected differences, ratings)
--    never come from here.
-- 2. tms.company_settings.ai_proactive_alerts - whether the proactive AI alerts ring this
--    company's bell. On by default: they are in-app only (tms.notification), addressed to the
--    office, never to a customer, and send nothing outside TMS.
-- 3. Two notification types, appended to the current ck_notification_type definition exactly as
--    V82 did (idempotent):
--      AI_DELAY_RISK_HIGH   - the delay-risk model (ADR-036) predicts HIGH for a trip on the road
--      AI_CRITICAL_FINDING  - the control-tower copilot (ADR-035) has a CRITICAL finding on a trip
--    Both are keyed TYPE:trip_id:date, so one trip rings at most once per type and day.
--
-- No table is created, no grant changes (tms_app already holds SELECT, INSERT, UPDATE on both
-- tables, and both already carry their tenant policies), no permission is added and no tenant
-- data is touched.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1 and 2. The company's hub settings
-- ---------------------------------------------------------------------------
ALTER TABLE tms.company_settings
    ADD COLUMN ai_value_assumptions jsonb,
    ADD COLUMN ai_proactive_alerts  boolean NOT NULL DEFAULT true;

ALTER TABLE tms.company_settings ADD CONSTRAINT ck_company_settings_ai_value_assumptions_shape
    CHECK (ai_value_assumptions IS NULL
        OR (jsonb_typeof(ai_value_assumptions) = 'object' AND length(ai_value_assumptions::text) <= 4000));

COMMENT ON COLUMN tms.company_settings.ai_value_assumptions IS
    'The assumptions behind the «Valor generado» page (V92, ADR-035 addendum): costPerKm, currency, '
    'planningMinutesPerOptimizedTrip, minutesPerDocumentRead, minutesPerOrderIntake, hourlyLaborCost, '
    'fallbackEmissionFactorKgPerKm, aiCostPerMillionTokens, aiCostCurrency. NULL = documented defaults. '
    'Shown on screen as assumptions; changed with intelligence.settings:manage.';

COMMENT ON COLUMN tms.company_settings.ai_proactive_alerts IS
    'Whether proactive AI alerts (AI_DELAY_RISK_HIGH, AI_CRITICAL_FINDING) ring this company''s bell '
    '(V92). In-app only; never a customer message.';

-- ---------------------------------------------------------------------------
-- 3. Notification types, appended to the current definition
-- ---------------------------------------------------------------------------
-- pg_get_constraintdef renders "CHECK ((type = ANY (ARRAY['A'::text, ...])))"; each new value is
-- put at the head of the array. Idempotent: a definition already naming the value is left alone.
DO $$
DECLARE
    definition text;
BEGIN
    SELECT pg_get_constraintdef(oid) INTO definition
      FROM pg_constraint
     WHERE conname = 'ck_notification_type' AND conrelid = 'tms.notification'::regclass;
    IF position('''AI_DELAY_RISK_HIGH''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''AI_DELAY_RISK_HIGH''::text, ');
    END IF;
    IF position('''AI_CRITICAL_FINDING''' IN definition) = 0 THEN
        definition := replace(definition, 'ARRAY[', 'ARRAY[''AI_CRITICAL_FINDING''::text, ');
    END IF;
    EXECUTE 'ALTER TABLE tms.notification DROP CONSTRAINT ck_notification_type';
    EXECUTE 'ALTER TABLE tms.notification ADD CONSTRAINT ck_notification_type ' || definition;
END
$$;
