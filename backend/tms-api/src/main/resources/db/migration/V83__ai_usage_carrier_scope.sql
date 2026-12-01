-- V83 - AI usage metered for the carrier portal (ADR-035 addendum, IA-6 "Asistente del conductor").
--
-- V77 closed tms.ai_usage to every carrier-portal transaction ("a carrier-portal transaction has no
-- AI feature"). IA-6 gives the driver one: classifying a problem they told in their own words. Its
-- model calls must be metered and count against the daily budget like every other call, or a fleet
-- of phones would spend the shipper's AI money invisibly.
--
-- 1. tms.ai_usage.carrier_id - the carrier a carrier-portal caller acted for; NULL for every office
--    call (all rows written before this migration).
-- 2. p_carrier_scope is replaced: an office transaction (no carrier) sees and writes every row of its
--    company as before; a carrier transaction sees only its own carrier's rows and may write only
--    rows of its own carrier for the driver-assist feature. A carrier still sees none of the
--    shipper's metering, and none of another carrier's.
--
-- No permission is added (IA-6 is gated by the existing portal.stop:execute plus the company's AI
-- switch), so no role grant changes.

ALTER TABLE tms.ai_usage
    ADD COLUMN carrier_id uuid NULL REFERENCES tms.carrier (id);

COMMENT ON COLUMN tms.ai_usage.carrier_id IS
    'The carrier a carrier-portal caller acted for (V83, IA-6); NULL for office calls. Carrier '
    'transactions read and write only their own carrier''s rows.';

DROP POLICY p_carrier_scope ON tms.ai_usage;

CREATE POLICY p_carrier_scope ON tms.ai_usage AS RESTRICTIVE
    FOR ALL TO tms_app
    USING (tms.current_carrier_id() IS NULL OR carrier_id = tms.current_carrier_id())
    WITH CHECK (
        tms.current_carrier_id() IS NULL
        OR (carrier_id = tms.current_carrier_id() AND feature = 'DRIVER_INCIDENT_ASSIST')
    );
