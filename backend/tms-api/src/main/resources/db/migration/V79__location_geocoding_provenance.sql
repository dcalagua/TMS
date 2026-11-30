-- ============================================================================
-- V79 - Where a location's coordinates came from
-- ============================================================================
-- Until now tms.location.latitude/longitude were a pair of numbers with no history: a point typed
-- by hand, one clicked on a map, one sent by an ERP and one a geocoder guessed from an address all
-- looked the same. With road routing (ADR-010 addendum) and route optimisation reading those
-- coordinates, the difference matters: a geocoder that matched only the district puts the stop
-- somewhere in the district, and a planner should be able to see that before trusting a sequence
-- built on it.
--
-- Three nullable columns, written by the application only:
--
--   geo_source    MANUAL         - typed, clicked on the map, imported or sent by an integration
--                 GEOCODED       - chosen from (or applied by) the geocoding port
--                 FIELD_CAPTURED - taken from a device standing at the place
--   geo_precision ADDRESS | STREET | LOCALITY | REGION - how fine the match was; only meaningful
--                 for GEOCODED and FIELD_CAPTURED, null for MANUAL
--   geocoded_at   when a GEOCODED point was applied
--
-- NULL is "not recorded", not MANUAL: rows that already have coordinates keep NULL. Nothing is
-- backfilled and no tenant data is touched - claiming that every existing point was typed by a
-- person would be inventing a fact.
--
-- RLS: tms.location already carries the V13 tenant policy; new columns inherit it.
-- ============================================================================

ALTER TABLE tms.location
    ADD COLUMN geo_source    text,
    ADD COLUMN geo_precision text,
    ADD COLUMN geocoded_at   timestamptz;

ALTER TABLE tms.location
    ADD CONSTRAINT ck_location_geo_source
        CHECK (geo_source IS NULL OR geo_source IN ('MANUAL', 'GEOCODED', 'FIELD_CAPTURED')),
    ADD CONSTRAINT ck_location_geo_precision
        CHECK (geo_precision IS NULL OR geo_precision IN ('ADDRESS', 'STREET', 'LOCALITY', 'REGION')),
    -- Provenance describes a point; with no point there is nothing to describe.
    ADD CONSTRAINT ck_location_geo_source_needs_coordinates
        CHECK (geo_source IS NULL OR (latitude IS NOT NULL AND longitude IS NOT NULL)),
    -- A typed point has no match precision, and a geocoding timestamp belongs to a geocoded one.
    ADD CONSTRAINT ck_location_geo_precision_not_manual
        CHECK (geo_precision IS NULL OR geo_source IN ('GEOCODED', 'FIELD_CAPTURED')),
    ADD CONSTRAINT ck_location_geocoded_at_only_geocoded
        CHECK (geocoded_at IS NULL OR geo_source = 'GEOCODED');

-- The bulk "geocode what has no coordinates" walks this set in code order, per company.
CREATE INDEX ix_location_missing_coordinates
    ON tms.location (company_id, code)
    WHERE latitude IS NULL AND active;

COMMENT ON COLUMN tms.location.geo_source IS
    'How the coordinates were obtained (V79): MANUAL (typed, clicked, imported or integrated), GEOCODED '
    '(geocoding port) or FIELD_CAPTURED (a device on site). NULL means not recorded - rows older than V79.';
COMMENT ON COLUMN tms.location.geo_precision IS
    'How fine a GEOCODED or FIELD_CAPTURED point is (V79): ADDRESS, STREET, LOCALITY or REGION. '
    'Null for MANUAL points.';
COMMENT ON COLUMN tms.location.geocoded_at IS
    'When a GEOCODED point was applied (V79). Null for every other source.';
