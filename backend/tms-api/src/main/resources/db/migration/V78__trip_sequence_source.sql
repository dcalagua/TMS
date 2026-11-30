-- ============================================================================
-- V78 - Who chose a trip's stop order, and what it saved (ADR-031)
-- ============================================================================
-- Route sequence optimisation proposes a stop order; a planner applies it, or reorders by hand in
-- the route editor. Either way the trip remembers that the order was chosen explicitly, how, when,
-- and the kilometres of the run just before and just after - the pair the "ahorro" KPI is computed
-- from, on the same routing-port figures (ADR-010) the trip workspace shows.
--
--   sequence_source       NULL (stops still in assignment order) | OPTIMIZED | MANUAL
--   sequence_changed_at   when it was last set
--   sequence_baseline_km  run kilometres before the last explicit resequencing
--   sequence_result_km    run kilometres after it
--
-- Columns on tms.trip rather than a table: one fact per trip, overwritten by the next resequencing,
-- and every change is also an audit event (TRIP / UPDATE, metadata change=STOP_SEQUENCE) carrying
-- both figures - so the history is in the audit trail, not in a second store. tms.trip already has
-- its tenant policy (ADR-005) and tms_app already holds UPDATE on it; nothing is granted here.
--
-- No business rows are seeded and no permission is added: optimising reads under
-- planning.trip:read and applies under planning.trip:manage, like the existing stop reorder.
-- ============================================================================

ALTER TABLE tms.trip
    ADD COLUMN sequence_source      text,
    ADD COLUMN sequence_changed_at  timestamptz,
    ADD COLUMN sequence_baseline_km numeric(12,3),
    ADD COLUMN sequence_result_km   numeric(12,3);

ALTER TABLE tms.trip ADD CONSTRAINT ck_trip_sequence_source
    CHECK (sequence_source IS NULL OR sequence_source IN ('OPTIMIZED', 'MANUAL'));

-- All four together or none: a source without its timestamp, or figures without a source, would be
-- a KPI nobody can attribute.
ALTER TABLE tms.trip ADD CONSTRAINT ck_trip_sequence_recorded_together
    CHECK ((sequence_source IS NULL AND sequence_changed_at IS NULL
                AND sequence_baseline_km IS NULL AND sequence_result_km IS NULL)
        OR (sequence_source IS NOT NULL AND sequence_changed_at IS NOT NULL
                AND sequence_baseline_km IS NOT NULL AND sequence_result_km IS NOT NULL));

ALTER TABLE tms.trip ADD CONSTRAINT ck_trip_sequence_km_nonnegative
    CHECK ((sequence_baseline_km IS NULL OR sequence_baseline_km >= 0)
        AND (sequence_result_km IS NULL OR sequence_result_km >= 0));

COMMENT ON COLUMN tms.trip.sequence_source IS
    'Who chose the current stop order (V78, ADR-031): OPTIMIZED (an optimiser proposal a planner '
    'applied) or MANUAL (the route editor). NULL while the stops are still in assignment order.';
COMMENT ON COLUMN tms.trip.sequence_baseline_km IS
    'Run kilometres just before the last explicit resequencing, from the routing port (V78).';
COMMENT ON COLUMN tms.trip.sequence_result_km IS
    'Run kilometres just after it (V78). baseline - result is the saving the optimiser reports.';
