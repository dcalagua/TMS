package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.settings.DispatchConfirmationMode;
import com.ebim.tms.shared.settings.LoadCheckMode;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import org.jspecify.annotations.Nullable;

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
 *
 * <p>{@code start} (ADR-044) is set only while the trip is upcoming: whether this caller may start it
 * with {@code POST /portal/trips/{id}/start}, and if not, every reason why, so the button can say it.
 */
@DeclaredNullability
public record PortalTripDetailView(PortalTripSummaryView trip, boolean evidenceEnabled, List<PortalStopView> stops,
        List<PortalIncidentView> incidents, @Nullable RouteChange routeChange, @Nullable TripStart start) {

    public PortalTripDetailView(PortalTripSummaryView trip, boolean evidenceEnabled, List<PortalStopView> stops,
            List<PortalIncidentView> incidents) {
        this(trip, evidenceEnabled, stops, incidents, null, null);
    }

    public PortalTripDetailView(PortalTripSummaryView trip, boolean evidenceEnabled, List<PortalStopView> stops,
            List<PortalIncidentView> incidents, RouteChange routeChange) {
        this(trip, evidenceEnabled, stops, incidents, routeChange, null);
    }

    /**
     * Whether the driver may start this upcoming trip (ADR-044).
     *
     * @param blockers every reason it may not, in the order of {@link TripStartPolicy.Blocker}. Empty when
     *     {@code allowed}. The dispatch checks of the office (vehicle operable, licence, compliance, availability,
     *     holds) are evaluated when the driver taps, and refuse with a 409 then.
     * @param dispatchMode the company's {@code dispatch_confirmation_mode}
     * @param loadCheckMode the company's load check mode
     */
    @DeclaredNullability
    public record TripStart(boolean allowed, List<TripStartPolicy.Blocker> blockers,
            DispatchConfirmationMode dispatchMode, LoadCheckMode loadCheckMode) {
    }

    /** The office's last change to the stop order on the road: when, and how it was chosen. */
    @DeclaredNullability
    public record RouteChange(OffsetDateTime changedAt, SequenceOptimizationView.ChangeSource source,
            BigDecimal baselineKm, BigDecimal resultKm) {
    }
}
