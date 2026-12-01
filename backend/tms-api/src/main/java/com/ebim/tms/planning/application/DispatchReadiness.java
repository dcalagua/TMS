package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.shared.reference.ComplianceFinding;
import com.ebim.tms.shared.reference.DriverLicenseStatus;
import com.ebim.tms.shared.reference.DriverLookupPort;
import com.ebim.tms.shared.reference.DriverReference;
import com.ebim.tms.shared.reference.FleetCompliancePort;
import com.ebim.tms.shared.reference.OrderHoldPort;
import com.ebim.tms.shared.reference.ResourceAvailabilityPort;
import com.ebim.tms.shared.reference.ResourceBlock;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * <b>The</b> list of reasons a committed trip cannot leave the dock (ADR-013 section 12).
 *
 * <p>Before this existed the list was written twice: {@code TripExecutionService.dispatch} refused
 * on five checks, and {@code ControlTowerService} re-derived two of them to warn a dispatcher at
 * 06:00. The two could drift, and a third reader - a warehouse system confirming that the truck
 * already left, which must <em>record</em> a failed check rather than refuse the fact - would have
 * made it three. Every reader now asks this class, and only decides what a blocker means to it:
 *
 * <ul>
 *   <li>a person dispatching: the first blocker is the 409 they read;</li>
 *   <li>the Control Tower: the blockers are its panel, judged at the planned departure;</li>
 *   <li>an external dispatch: the blockers become discrepancies on the document, because the truck
 *       is gone whatever TMS thinks of it.</li>
 * </ul>
 *
 * <p><b>Order matters.</b> {@link #evaluate} returns blockers in the order the gate has always
 * tried them - vehicle, driver, carrier, resources - so the first one is the sentence a
 * dispatcher has always been shown.
 *
 * <p>Nothing here is a new rule. Each check still has its layers underneath: {@code Trip} refuses
 * in the aggregate and the V25/V42 constraints refuse in the database.
 */
@Component
public class DispatchReadiness {

    /** Which checks a reader wants; the gate wants all of them. */
    public enum Check {
        VEHICLE_OPERABLE,
        DRIVER_OPERABLE,
        CARRIER_OWNS_VEHICLE,
        RESOURCES_AVAILABLE,
        /** No order on the trip has an active blocking hold (ADR-014 section 7). */
        ORDERS_NOT_HELD,
        /**
         * Neither the vehicle nor the driver carries an expired compliance paper whose company policy
         * blocks (V72). Last, so the sentence a dispatcher has always been shown first is unchanged.
         */
        COMPLIANCE_DOCUMENTS
    }

    /** Why a trip cannot leave, stable enough for a client to switch on. */
    public enum BlockerCode {
        NO_VEHICLE,
        VEHICLE_NOT_OPERABLE,
        DRIVER_NOT_ACTIVE,
        DRIVER_LICENCE_EXPIRED,
        AWAITING_CARRIER_VEHICLE,
        VEHICLE_UNAVAILABLE,
        DRIVER_UNAVAILABLE,
        ORDER_HOLD_ON_COMMITTED_TRIP,
        COMPLIANCE_DOCUMENT_EXPIRED
    }

    /**
     * One reason.
     *
     * @param message the sentence the gate refuses with, naming the trip
     * @param detail  the short form a board shows beside a trip it already names
     */
    public record Blocker(BlockerCode code, String message, String detail) {
    }

    public static final Set<Check> ALL = EnumSet.allOf(Check.class);

    private final VehicleLookupPort vehicleLookupPort;
    private final DriverLookupPort driverLookupPort;
    private final ResourceAvailabilityPort resourceAvailabilityPort;
    private final CommittedOrderHolds committedOrderHolds;
    private final FleetCompliancePort fleetCompliancePort;

    public DispatchReadiness(VehicleLookupPort vehicleLookupPort, DriverLookupPort driverLookupPort,
            ResourceAvailabilityPort resourceAvailabilityPort, CommittedOrderHolds committedOrderHolds,
            FleetCompliancePort fleetCompliancePort) {
        this.fleetCompliancePort = fleetCompliancePort;
        this.vehicleLookupPort = vehicleLookupPort;
        this.driverLookupPort = driverLookupPort;
        this.resourceAvailabilityPort = resourceAvailabilityPort;
        this.committedOrderHolds = committedOrderHolds;
    }

    /** Every blocker for a departure at {@code at}, in the order the gate tries them. */
    public List<Blocker> evaluate(CompanyScope scope, Trip trip, OffsetDateTime at) {
        return evaluate(scope, trip, at, ALL);
    }

    /** The blockers among {@code checks} only, in the gate's order. */
    public List<Blocker> evaluate(CompanyScope scope, Trip trip, OffsetDateTime at, Set<Check> checks) {
        List<Blocker> blockers = new ArrayList<>();
        if (checks.contains(Check.VEHICLE_OPERABLE)) {
            vehicle(scope, trip).ifPresent(blockers::add);
        }
        if (checks.contains(Check.DRIVER_OPERABLE)) {
            driver(scope, trip).ifPresent(blockers::add);
        }
        if (checks.contains(Check.CARRIER_OWNS_VEHICLE)) {
            carrier(trip).ifPresent(blockers::add);
        }
        if (checks.contains(Check.RESOURCES_AVAILABLE) && at != null) {
            resources(scope, trip, at).ifPresent(blockers::add);
        }
        if (checks.contains(Check.ORDERS_NOT_HELD)) {
            heldOrders(scope, trip).ifPresent(blockers::add);
        }
        if (checks.contains(Check.COMPLIANCE_DOCUMENTS)) {
            compliance(scope, trip).ifPresent(blockers::add);
        }
        return List.copyOf(blockers);
    }

    /**
     * The vehicle must still be one this company may send out. A committed trip without one is
     * unreachable through the API ({@code ck_trip_confirmed_is_complete}, V25); it is reported
     * anyway so that a raw data fix produces this sentence and not a {@code NullPointerException}.
     */
    Optional<Blocker> vehicle(CompanyScope scope, Trip trip) {
        UUID vehicleId = trip.vehicleId();
        if (vehicleId == null) {
            return Optional.of(new Blocker(BlockerCode.NO_VEHICLE,
                    "Trip " + trip.tripNumber() + " has no vehicle assigned.", "No vehicle assigned."));
        }
        if (vehicleLookupPort.findAssignable(vehicleId, scope.companyId()).isEmpty()) {
            return Optional.of(new Blocker(BlockerCode.VEHICLE_NOT_OPERABLE,
                    "Trip " + trip.tripNumber() + " is assigned a vehicle that is no longer active and available.",
                    "The vehicle is no longer active and available."));
        }
        return Optional.empty();
    }

    /**
     * A named driver must still be active and licensed today in the company's zone. A trip with no
     * driver passes: naming one is never required (V26).
     */
    Optional<Blocker> driver(CompanyScope scope, Trip trip) {
        UUID driverId = trip.driverId();
        if (driverId == null) {
            return Optional.empty();
        }
        Optional<DriverReference> driver = driverLookupPort.findAssignable(driverId, scope.companyId());
        if (driver.isEmpty()) {
            return Optional.of(new Blocker(BlockerCode.DRIVER_NOT_ACTIVE,
                    "Trip " + trip.tripNumber() + " is assigned a driver who is no longer active.",
                    "The driver is no longer active."));
        }
        if (driver.get().licenseStatusOn(scope.today()) == DriverLicenseStatus.EXPIRED) {
            return Optional.of(new Blocker(BlockerCode.DRIVER_LICENCE_EXPIRED,
                    "Driver " + driver.get().code() + " has a licence that expired on "
                            + driver.get().licenseExpiresOn() + " and cannot run trip " + trip.tripNumber() + ".",
                    "Driver licence expired on " + driver.get().licenseExpiresOn() + "."));
        }
        return Optional.empty();
    }

    /**
     * An expired compliance paper of the vehicle or the driver whose company policy blocks (V72),
     * judged today in the company's zone like the licence. A paper that is only unrecorded, or whose
     * policy only warns, never stops a truck. Names every blocking paper.
     */
    Optional<Blocker> compliance(CompanyScope scope, Trip trip) {
        if (trip.vehicleId() == null && trip.driverId() == null) {
            return Optional.empty();
        }
        List<ComplianceFinding> blocking =
                fleetCompliancePort.blockingFor(scope.companyId(), trip.vehicleId(), trip.driverId(), scope.today());
        if (blocking.isEmpty()) {
            return Optional.empty();
        }
        String detail = blocking.stream().map(ComplianceFinding::describe).collect(Collectors.joining(" "));
        return Optional.of(new Blocker(BlockerCode.COMPLIANCE_DOCUMENT_EXPIRED,
                "Trip " + trip.tripNumber() + " cannot depart: " + detail, detail));
    }

    /** Accepted by a carrier that does not own the vehicle on it (V42, debt D2). */
    Optional<Blocker> carrier(Trip trip) {
        if (!trip.awaitsCarrierVehicle()) {
            return Optional.empty();
        }
        return Optional.of(new Blocker(BlockerCode.AWAITING_CARRIER_VEHICLE,
                "Trip " + trip.tripNumber() + " was accepted by a carrier that does not"
                        + " own the vehicle assigned to it. Assign one of that carrier's vehicles before dispatching.",
                "Accepted by a carrier that does not own the vehicle assigned to it."));
    }

    /**
     * No order on the trip may carry an active blocking hold (ADR-014 section 7). A hold placed after
     * planning unplans nothing; it stops the truck instead, until somebody lifts it or cancels and
     * replans the trip. Names every held order, so the dispatcher knows whom to call.
     */
    Optional<Blocker> heldOrders(CompanyScope scope, Trip trip) {
        if (trip.id() == null) {
            // Never persisted, so nothing can be assigned to it yet.
            return Optional.empty();
        }
        List<OrderHoldPort.HeldOrder> held = committedOrderHolds.onTrips(scope.companyId(), List.of(trip.id()))
                .getOrDefault(trip.id(), List.of());
        if (held.isEmpty()) {
            return Optional.empty();
        }
        String orders = held.stream()
                .map(order -> order.orderNumber() + " (" + String.join(", ", order.holdTypes()) + ")")
                .collect(Collectors.joining(", "));
        boolean one = held.size() == 1;
        return Optional.of(new Blocker(BlockerCode.ORDER_HOLD_ON_COMMITTED_TRIP,
                "Trip " + trip.tripNumber() + " cannot depart: order" + (one ? " " : "s ") + orders
                        + (one ? " has" : " have") + " an active blocking hold. Release the hold, or cancel the "
                        + "trip and replan.",
                "Held order" + (one ? ": " : "s: ") + orders + "."));
    }

    /**
     * The orders on each of {@code tripIds} with an active blocking hold, batched - the Control Tower's
     * advisory reads this rather than evaluating every trip one by one.
     */
    public Map<UUID, List<OrderHoldPort.HeldOrder>> heldOrdersOn(CompanyScope scope, Collection<UUID> tripIds) {
        return committedOrderHolds.onTrips(scope.companyId(), tripIds);
    }

    /**
     * {@link Check#RESOURCES_AVAILABLE} for many shipments, each at its own planned departure, in one
     * read (workstream E2). The answer per shipment is the one {@link #evaluate} gives for that check;
     * a shipment without a planned departure is not asked, exactly as {@code evaluate} skips it.
     *
     * @return the blocker per trip id; a free shipment is absent
     */
    public Map<UUID, Blocker> resourcesAtPlannedDeparture(CompanyScope scope, Collection<Trip> trips) {
        Map<UUID, Trip> byId = new LinkedHashMap<>();
        List<ResourceAvailabilityPort.ResourceCheck> checks = new ArrayList<>();
        for (Trip trip : trips) {
            if (trip.plannedDepartureAt() != null) {
                byId.put(trip.id(), trip);
                checks.add(new ResourceAvailabilityPort.ResourceCheck(trip.id(), trip.vehicleId(), trip.driverId(),
                        trip.plannedDepartureAt()));
            }
        }
        Map<UUID, Blocker> blockers = new LinkedHashMap<>();
        resourceAvailabilityPort.findBlocks(scope.companyId(), checks)
                .forEach((tripId, block) -> blockers.put(tripId, toBlocker(byId.get(tripId), block)));
        return blockers;
    }

    /** Neither the vehicle nor the driver may be blocked at {@code at} (V42). */
    Optional<Blocker> resources(CompanyScope scope, Trip trip, OffsetDateTime at) {
        return resourceAvailabilityPort.findBlock(scope.companyId(), trip.vehicleId(), trip.driverId(), at)
                .map(block -> toBlocker(trip, block));
    }

    private static Blocker toBlocker(Trip trip, ResourceBlock block) {
        return new Blocker(
                "vehicle".equals(block.resource()) ? BlockerCode.VEHICLE_UNAVAILABLE : BlockerCode.DRIVER_UNAVAILABLE,
                "Trip " + trip.tripNumber() + " cannot depart: its " + block.resource() + " is unavailable ("
                        + block.reason() + ") until " + block.endsAt() + ".",
                "Unavailable (" + block.reason() + ") until " + block.endsAt() + ".");
    }
}
