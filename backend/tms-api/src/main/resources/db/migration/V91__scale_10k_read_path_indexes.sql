-- =============================================================================
-- V91 - Read-path indexes for the 10,000 orders/day scale run (workstream E2)
--
-- Indexes only; no structural change. Measured on the scale dataset of
-- docs/performance/SCALE_10K_2026-12.md (2 companies, 465,000 orders over 30 days,
-- 18,300 trips, 436,500 stops), where each one serves a read whose plan otherwise
-- grows with history rather than with the answer. Every index leads with
-- company_id, the column the tenant RLS of ADR-005 and every service query filter
-- on, so the tenant predicate is an index condition and never a filter.
--
-- Operational note. Flyway runs each migration in a transaction, where
-- CREATE INDEX CONCURRENTLY is not allowed, so these take a SHARE lock on their
-- table while they build: writes to external_dispatch and carrier_invoice wait,
-- reads do not. Both tables are small next to transport_order/trip_stop (one row
-- per dispatch, one per carrier invoice), and the build is seconds at the volumes
-- above. A database much larger than that can create the same indexes beforehand,
-- outside Flyway and without blocking writes:
--     CREATE INDEX CONCURRENTLY IF NOT EXISTS <same definition>;
-- after which this migration's IF NOT EXISTS makes it a no-op.
-- =============================================================================

-- ---------------------------------------------------------------------------
-- Shipment tracking: the range's dispatches first, then their trips
-- ---------------------------------------------------------------------------
-- GET /api/v1/monitoring/shipment-tracking (and /summary) filter on the date the
-- warehouse dispatched (ADR-019). ShipmentTrackingQueries now states that range as
-- a semi-join on external_dispatch, which this index answers directly: the current
-- (non-superseded) dispatches of the company inside the range. Before, the range
-- was applied only after visiting every trip the company ever ran.
CREATE INDEX IF NOT EXISTS ix_external_dispatch_company_dispatched
    ON tms.external_dispatch (company_id, actual_dispatch_at)
    WHERE superseded_at IS NULL AND trip_id IS NOT NULL;

-- ---------------------------------------------------------------------------
-- Carrier invoice list: a stable newest-first order
-- ---------------------------------------------------------------------------
-- GET /api/v1/settlement/invoices had no ORDER BY at all, so a page boundary was
-- whatever the plan produced. SettlementService.list now sorts by invoice date,
-- creation and id (descending); these two indexes read that order straight off the
-- index for the unfiltered list and for one carrier's list, instead of sorting the
-- company's whole invoice history on every page.
CREATE INDEX IF NOT EXISTS ix_carrier_invoice_company_listing
    ON tms.carrier_invoice (company_id, invoice_date DESC, created_at DESC, id DESC);

CREATE INDEX IF NOT EXISTS ix_carrier_invoice_company_carrier_listing
    ON tms.carrier_invoice (company_id, carrier_id, invoice_date DESC, created_at DESC, id DESC);
