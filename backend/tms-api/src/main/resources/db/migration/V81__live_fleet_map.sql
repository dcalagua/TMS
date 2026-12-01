-- TMS by EBIM - V81 live fleet map (ADR-033).
--
-- Two small things, and deliberately no table:
--
--   1. The carrier portal becomes a position source (ADR-033 section 3). A carrier session now
--      writes tms.tracking_position through the same intake as any feed (TrackingIngestionService,
--      provider 'carrier-portal'), so the table gets the same RESTRICTIVE carrier policy V57/V70 put
--      on every execution table: a carrier session reads and writes positions of its own carrier's
--      trips only. Office transactions (NULL tms.current_carrier_id()) are untouched.
--
--   2. The live fleet map (GET /monitoring/live-fleet) asks one question every 20-30 seconds per
--      open screen: "which of this company's trips are on the road". No index answers it today -
--      ix_trip_company walks every trip the company ever had, and ix_trip_company_planning_date
--      needs a date the map does not have. A partial index over IN_TRANSIT trips holds a few
--      hundred rows at the design target, whatever the history.
--
-- What is NOT here:
--   * no index for "latest position per trip": ix_tracking_position_trip_recent (V29) is exactly
--     (company_id, trip_id, occurred_at DESC), and the live map reads it with one LIMIT 1 probe per
--     trip on the road;
--   * no new permission: reporting the phone's position is part of executing my trip
--     (portal.stop:execute, V70) and reading the map is monitoring.transport:read (V3);
--   * no new provider value list: tracking_position.provider is a slug by design (V29), and the
--     portal writes 'carrier-portal', the demo simulator 'demo-simulator';
--   * no column for the phone's accuracy: a fix worse than the portal's threshold is dropped at
--     intake rather than stored with a caveat nobody reads.

-- ---------------------------------------------------------------------------
-- 1. Carrier scope on tracking positions
-- ---------------------------------------------------------------------------
CREATE POLICY p_carrier_scope ON tms.tracking_position AS RESTRICTIVE FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL
           OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id))
    WITH CHECK (tms.current_carrier_id() IS NULL
           OR EXISTS (SELECT 1 FROM tms.trip t WHERE t.id = trip_id));

-- ---------------------------------------------------------------------------
-- 2. Trips on the road, per company
-- ---------------------------------------------------------------------------
CREATE INDEX ix_trip_company_on_road
    ON tms.trip (company_id)
    WHERE status = 'IN_TRANSIT';

COMMENT ON INDEX tms.ix_trip_company_on_road IS
    'The live fleet map''s base question (ADR-033): this company''s trips on the road. Partial, so its '
    'size is the fleet out today and never the trip history.';
