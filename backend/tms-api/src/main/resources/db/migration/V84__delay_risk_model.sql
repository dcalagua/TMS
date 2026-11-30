-- ============================================================================
-- V84 - Predictive delay risk: the per-company fitted model (ADR-036)
-- ============================================================================
-- IA-8. A transparent statistical model, fitted from the company's own served stops, that
-- estimates for each stop still to be served the probability of arriving after its window closes
-- and the expected delay. The fitting and the prediction live in Java
-- (com.ebim.tms.intelligence.application.delayrisk); this table only keeps what a fit produced so
-- that a prediction is cheap and on read.
--
--   * One row per company: the latest fit replaces the previous one (upsert). A fit is a cache of
--     arithmetic over planning's own history, reproducible at any time from that history, so the
--     previous version is not a record worth keeping - the audit trail names who refitted when.
--   * model_json holds smoothed lateness rates per feature value (carrier, carrier x zone, route,
--     vehicle type, weekday, hour bucket, plan slack, running delay, incidents, leg slowness), the
--     per-destination leg and service-time statistics and the two fitted scalars. Counts and rates
--     only: no names, no plates, no free text - the names are resolved again on read.
--   * Nothing here moves a lifecycle or notifies anybody (ADR-036 section 5, ADR-007's spirit).
--
-- No permission is added: reading reuses intelligence.copilot:read, refitting reuses
-- intelligence.settings:manage. Nothing is backfilled and no tenant data is touched.
-- ============================================================================

CREATE TABLE tms.delay_risk_model (
    company_id      uuid        NOT NULL,
    -- Bumped by the code when the feature set or the JSON shape changes; a row written by an
    -- older shape is ignored on read and the prediction falls back to the rule until a refit.
    model_version   integer     NOT NULL,
    fitted_at       timestamptz NOT NULL,
    -- Who asked for the fit, or NULL for the scheduled job.
    fitted_by       uuid,
    -- The planning dates of the history the fit read, both ends inclusive.
    window_from     date        NOT NULL,
    window_to       date        NOT NULL,
    -- Served stops with a window and a recorded arrival that the fit used, and how many were late.
    sample_size     integer     NOT NULL,
    late_count      integer     NOT NULL,
    model_json      jsonb       NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_delay_risk_model PRIMARY KEY (company_id),
    CONSTRAINT fk_delay_risk_model_company FOREIGN KEY (company_id)
        REFERENCES tms.company (id) ON DELETE RESTRICT,
    CONSTRAINT fk_delay_risk_model_fitted_by FOREIGN KEY (fitted_by)
        REFERENCES tms.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT ck_delay_risk_model_version CHECK (model_version >= 1),
    CONSTRAINT ck_delay_risk_model_window CHECK (window_from <= window_to),
    CONSTRAINT ck_delay_risk_model_counts CHECK (sample_size >= 0 AND late_count >= 0
        AND late_count <= sample_size),
    CONSTRAINT ck_delay_risk_model_json_object CHECK (jsonb_typeof(model_json) = 'object')
);

COMMENT ON TABLE tms.delay_risk_model IS
    'The latest fitted delay-risk model of a company (V84, ADR-036): smoothed lateness rates per '
    'feature value and per-destination leg/service statistics learned from its own served stops. '
    'One row per company, replaced by each fit. Informs people; never moves a lifecycle and never '
    'notifies a customer.';
COMMENT ON COLUMN tms.delay_risk_model.model_json IS
    'Counts, rates and two fitted scalars only - no names, plates or free text (ADR-036).';

CREATE TRIGGER tr_delay_risk_model_set_updated_at
    BEFORE UPDATE ON tms.delay_risk_model
    FOR EACH ROW EXECUTE FUNCTION tms.set_updated_at();

-- ---------------------------------------------------------------------------
-- Tenant isolation (ADR-005), the carrier boundary (ADR-018) and least privilege (V50)
-- ---------------------------------------------------------------------------
ALTER TABLE tms.delay_risk_model ENABLE ROW LEVEL SECURITY;

-- A fit is replaced, never removed: V13's default privileges attach all four verbs, the REVOKE
-- withholds DELETE.
REVOKE DELETE ON tms.delay_risk_model FROM tms_app;
GRANT SELECT, INSERT, UPDATE ON tms.delay_risk_model TO tms_app;

CREATE POLICY p_tenant_company_scope ON tms.delay_risk_model
    FOR ALL TO tms_app
    USING (company_id = tms.current_company_id())
    WITH CHECK (company_id = tms.current_company_id());

-- A carrier-portal transaction has no copilot and sees none of the shipper's model, which ranks
-- carriers against each other.
CREATE POLICY p_carrier_scope ON tms.delay_risk_model AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL)
    WITH CHECK (tms.current_carrier_id() IS NULL);
