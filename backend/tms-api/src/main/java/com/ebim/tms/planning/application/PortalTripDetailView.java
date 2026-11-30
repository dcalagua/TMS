package com.ebim.tms.planning.application;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * One trip in the carrier portal (ADR-018): its stops in sequence and the documents to report at
 * each. {@code evidenceEnabled} false means this deployment stores no photos, so a document can be
 * reported rejected or not delivered but not delivered, and a delivery result is recorded without
 * evidence (V70).
 *
 * <p>{@code incidents} (V70) are the trip's problems - the ones the carrier reported and the ones
 * the office did - so the driver sees what is already on file before reporting it again.
 *
 * <p>{@code routeChange} (ADR-037) is set when the office changed the stop order after the trip left
 * - a re-optimisation on the road or an urgent stop - so the portal shows «La oficina reordenó tus
 * paradas» above the stops, which are already in the new order. Null otherwise.
 */
public record PortalTripDetailView(PortalTripSummaryView trip, boolean evidenceEnabled, List<PortalStopView> stops,
        List<PortalIncidentView> incidents, RouteChange routeChange) {

    public PortalTripDetailView(PortalTripSummaryView trip, boolean evidenceEnabled, List<PortalStopView> stops,
            List<PortalIncidentView> incidents) {
        this(trip, evidenceEnabled, stops, incidents, null);
    }

    /** The office's last change to the stop order on the road: when, and how it was chosen. */
    public record RouteChange(OffsetDateTime changedAt, String source, BigDecimal baselineKm, BigDecimal resultKm) {
    }
}
