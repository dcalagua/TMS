package com.ebim.tms.planning.application.port;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The live fleet map's reads (ADR-033). Implemented in {@code infrastructure} over JDBC. */
public interface LiveFleetQueriesPort {

    /** A trip on the road, with what the map needs from planning's side. */
    record OnRoadTrip(UUID tripId, String shipmentNumber, UUID carrierId, UUID vehicleId, UUID driverId,
            UUID planningRunId, OffsetDateTime actualDepartureAt, OffsetDateTime plannedDepartureAt,
            String dispatchPlate, String dispatchDriverName, int stopsTotal, int stopsDone, int openIncidents,
            NextStop nextStop) {
    }

    /** The first unresolved stop by sequence, or {@code null} when every stop is resolved. */
    record NextStop(UUID stopId, int sequence, UUID destinationId, String executionStatus,
            LocalTime windowStart, LocalTime windowEnd, OffsetDateTime plannedEtaAt, String plannedEtaSource,
            OffsetDateTime actualArrivalAt) {
    }

    /** One stop of one trip, for the detail drawer and the simulator. */
    record StopRow(UUID stopId, UUID tripId, int sequence, UUID destinationId, String executionStatus,
            LocalTime windowStart, LocalTime windowEnd, OffsetDateTime plannedEtaAt, OffsetDateTime actualArrivalAt,
            OffsetDateTime actualDepartureAt) {
    }

    /**
     * Cross-tenant, for the demo simulator's scheduled pass only (ADR-033 section 6): which
     * companies have a trip on the road. Runs on the owner connection of a scheduled thread, like
     * {@code TenderWaterfallRepository.findCompaniesWithDueWaterfalls}; the work itself then runs
     * bound to each company.
     */
    List<UUID> companiesWithTripsOnRoad();

    /** This company's trips on the road, by shipment number, at most {@code limit}. */
    List<OnRoadTrip> onRoad(UUID companyId, int limit);

    /** One trip on the road, or empty when it is not on the road (or not this company's). */
    java.util.Optional<OnRoadTrip> onRoadTrip(UUID companyId, UUID tripId);

    /** Every stop of the listed trips, by trip and sequence. */
    List<StopRow> stopsOf(UUID companyId, java.util.Collection<UUID> tripIds);
}
