-- ============================================================================
-- V99 - Trip execution review: «Retroalimentación de viajes», phase 1 (ADR-047)
-- ============================================================================
-- Numbered V99 because V95-V98 are taken by sibling branches of the same release (ADR-043, ADR-044,
-- ADR-045, ADR-046).
--
-- What happened on the road, read back from facts TMS already keeps - the GPS track (V29/V81), the stop
-- times (V27), the arrival position (V75), the planned departure and service times - and kept as
-- findings: an unplanned long stop, slow movement (probable congestion), a long wait at a customer, a
-- late departure from the depot, stops served out of order, an arrival the GPS saw but nobody marked,
-- and a customer location that looks wrong.
--
-- Derived data, informative only (ADR-007): a finding never moves a trip, a stop or an order. The
-- analysis of a trip is replaced as a whole when it is recomputed, so the rows may be deleted by the
-- runtime role - nothing here is a record of a decision.
--
-- 1. tms.trip_execution_review   - one row per analysed trip: GPS coverage, km, when.
-- 2. tms.trip_execution_finding  - the findings of that analysis.
-- Tenancy: p_tenant_company_scope (ADR-005). Carrier sessions see nothing (office analytics): RESTRICTIVE
-- p_carrier_scope with current_carrier_id() IS NULL, V72's pattern.
-- ============================================================================

CREATE TABLE tms.trip_execution_review (
    trip_id               uuid          NOT NULL,
    company_id            uuid          NOT NULL,
    trip_status           text          NOT NULL,
    gps_quality           text          NOT NULL,
    position_count        integer       NOT NULL,
    coverage_pct          numeric(5, 2),
    largest_gap_minutes   integer,
    planned_km            numeric(10, 2),
    driven_km             numeric(10, 2),
    finding_count         integer       NOT NULL,
    analysis_version      integer       NOT NULL,
    analyzed_at           timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT pk_trip_execution_review PRIMARY KEY (trip_id),
    CONSTRAINT fk_trip_execution_review_trip FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT ck_trip_execution_review_gps_quality CHECK (gps_quality IN ('COMPLETE', 'PARTIAL', 'NONE')),
    CONSTRAINT ck_trip_execution_review_counts CHECK (position_count >= 0 AND finding_count >= 0),
    CONSTRAINT ck_trip_execution_review_coverage CHECK (coverage_pct IS NULL OR coverage_pct BETWEEN 0 AND 100)
);

CREATE INDEX ix_trip_execution_review_company ON tms.trip_execution_review (company_id, analyzed_at DESC);

COMMENT ON TABLE tms.trip_execution_review IS
    'ADR-047: the latest execution review of a trip - how well the GPS covered it and how many findings it has. '
    'Derived and replaceable; informs, never moves a lifecycle (ADR-007).';

CREATE TABLE tms.trip_execution_finding (
    id                 uuid          NOT NULL DEFAULT gen_random_uuid(),
    company_id         uuid          NOT NULL,
    trip_id            uuid          NOT NULL,
    trip_stop_id       uuid,
    location_id        uuid,
    finding_type       text          NOT NULL,
    severity           text          NOT NULL,
    started_at         timestamptz   NOT NULL,
    ended_at           timestamptz,
    duration_minutes   numeric(8, 1),
    latitude           numeric(9, 6),
    longitude          numeric(9, 6),
    distance_m         integer,
    expected_minutes   numeric(8, 1),
    actual_minutes     numeric(8, 1),
    detail             text,
    created_at         timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT pk_trip_execution_finding PRIMARY KEY (id),
    CONSTRAINT fk_trip_execution_finding_review FOREIGN KEY (trip_id)
        REFERENCES tms.trip_execution_review (trip_id) ON DELETE CASCADE,
    CONSTRAINT fk_trip_execution_finding_trip FOREIGN KEY (trip_id, company_id)
        REFERENCES tms.trip (id, company_id) ON DELETE RESTRICT,
    CONSTRAINT ck_trip_execution_finding_type CHECK (finding_type IN (
        'LONG_STOP', 'SLOW_MOVEMENT', 'CUSTOMER_WAIT', 'DEPOT_DELAY', 'OUT_OF_SEQUENCE',
        'ARRIVAL_NOT_MARKED', 'LOCATION_MISMATCH')),
    CONSTRAINT ck_trip_execution_finding_severity CHECK (severity IN ('INFO', 'WARNING')),
    CONSTRAINT ck_trip_execution_finding_times CHECK (ended_at IS NULL OR ended_at >= started_at),
    CONSTRAINT ck_trip_execution_finding_position CHECK ((latitude IS NULL) = (longitude IS NULL)),
    CONSTRAINT ck_trip_execution_finding_detail CHECK (detail IS NULL OR char_length(detail) <= 2000)
);

CREATE INDEX ix_trip_execution_finding_trip ON tms.trip_execution_finding (company_id, trip_id);
CREATE INDEX ix_trip_execution_finding_type_time
    ON tms.trip_execution_finding (company_id, finding_type, started_at DESC);
CREATE INDEX ix_trip_execution_finding_location
    ON tms.trip_execution_finding (company_id, location_id) WHERE location_id IS NOT NULL;

COMMENT ON TABLE tms.trip_execution_finding IS
    'ADR-047: one thing worth a person''s attention in how a trip ran - LONG_STOP, SLOW_MOVEMENT, '
    'CUSTOMER_WAIT, DEPOT_DELAY, OUT_OF_SEQUENCE, ARRIVAL_NOT_MARKED, LOCATION_MISMATCH. Derived from the GPS '
    'track and the stop times; replaced with its review; never moves a lifecycle.';

-- Tenancy -------------------------------------------------------------------
ALTER TABLE tms.trip_execution_review ENABLE ROW LEVEL SECURITY;
ALTER TABLE tms.trip_execution_finding ENABLE ROW LEVEL SECURITY;

GRANT SELECT, INSERT, UPDATE, DELETE ON tms.trip_execution_review TO tms_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON tms.trip_execution_finding TO tms_app;

DO $$
DECLARE
    analytic text;
BEGIN
    FOREACH analytic IN ARRAY ARRAY['trip_execution_review', 'trip_execution_finding']
    LOOP
        EXECUTE format(
            'CREATE POLICY p_tenant_company_scope ON tms.%I FOR ALL TO tms_app
                 USING (company_id = tms.current_company_id())
                 WITH CHECK (company_id = tms.current_company_id())', analytic);
        -- The office's analysis of a carrier's work is not the carrier's to read (V71/V72's rule).
        EXECUTE format(
            'CREATE POLICY p_carrier_scope ON tms.%I AS RESTRICTIVE FOR ALL TO tms_app
                 USING (tms.current_carrier_id() IS NULL)
                 WITH CHECK (tms.current_carrier_id() IS NULL)', analytic);
    END LOOP;
END
$$;
