package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.planning.application.ProposalPricing.UnpricedReason;
import com.ebim.tms.shared.reference.CarrierQuotationPort;
import com.ebim.tms.shared.reference.CarrierQuote;
import com.ebim.tms.shared.reference.OwnFleetProposalCostingPort;
import com.ebim.tms.shared.reference.TransportCostQuote;
import com.ebim.tms.shared.reference.CostableTrip;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Prices a plan nobody has committed to yet (JOB 11, closing open debt D1).
 *
 * <p>{@code PlanningKpis.totalCost} was null by design and said so: "pricing a hypothetical trip
 * needs a rating port that takes a proposal rather than a persisted shipment". V39 built the rating
 * and JOB 07 built {@link CarrierQuotationPort}, which already prices a shipment against a carrier
 * it does not have - a tender. A proposal is the same question one step earlier, and this asks it
 * through the same port, the same selector and the same calculator.
 *
 * <p>That sameness is the point. A plan compared on price and the invoice that eventually follows
 * it must come from one set of rules; two code paths computing "the price" is precisely how those
 * two numbers come to differ.
 *
 * <h2>What it refuses to do</h2>
 *
 * <p><b>No partial totals.</b> If any proposed trip cannot be priced, there is no total - only a
 * reason and the count of the trips that could be. A sum that silently omits the three trips nobody
 * has an agreement for makes the worse plan look cheaper, and comparing engines on cost is the entire
 * purpose of the figure.
 *
 * <p><b>No currency conversion.</b> Agreements in different currencies do not add up. This product
 * invents no FX rate (V30), and {@code CarrierQuote} already refuses the same thing when ranking
 * carriers.
 *
 * <p><b>No invented distance.</b> A trip whose legs the travel matrix does not all know is priced
 * with a null distance, so a per-kilometre component reports itself non-calculable rather than
 * being multiplied by a pile of zeros. {@link TravelMatrix#knows} is what makes that visible -
 * {@code distanceKm} answers zero for an unknown leg, which is right for planning and wrong here.
 */
@Service
public class ProposalPricer {

    private final CarrierQuotationPort quotationPort;

    private final OwnFleetProposalCostingPort ownFleetCostingPort;

    public ProposalPricer(CarrierQuotationPort quotationPort, OwnFleetProposalCostingPort ownFleetCostingPort) {
        this.quotationPort = quotationPort;
        this.ownFleetCostingPort = ownFleetCostingPort;
    }

    /**
     * What this plan would cost, or why that cannot be said.
     *
     * <p>Never throws. A plan that cannot be priced is an ordinary outcome - most installations
     * have agreements for some carriers and not others - and a planning run must not fail because
     * of it.
     */
    public ProposalPricing price(UUID companyId, PlanningInput input, List<ProposedTrip> trips) {
        if (trips.isEmpty()) {
            return ProposalPricing.none(UnpricedReason.NO_TRIPS, 0, 0);
        }

        Map<UUID, VehicleCapacityReference> vehicles = input.vehicles().stream()
                .collect(Collectors.toMap(VehicleCapacityReference::id, Function.identity(),
                        (first, second) -> first));
        Map<UUID, PlannableOrder> orders = input.orders().stream()
                .collect(Collectors.toMap(PlannableOrder::id, Function.identity(),
                        (first, second) -> first));

        BigDecimal total = BigDecimal.ZERO;
        String currency = null;
        int priced = 0;
        int ownFleetCosted = 0;
        int incomplete = 0;
        // The first thing that denies the plan a total. The loop goes on after it: the count says how many trips
        // have a price, not how many were looked at before the first that has none.
        UnpricedReason refusal = null;

        for (ProposedTrip proposed : trips) {
            VehicleCapacityReference vehicle = vehicles.get(proposed.vehicleId());
            boolean ownFleet = vehicle != null && vehicle.carrierId() == null;
            Optional<Price> found = ownFleet ? ownFleetPrice(companyId, input, proposed)
                    : quote(companyId, input, proposed, vehicles, orders)
                            .map(quote -> new Price(quote.amount(), quote.currency(), quote.estimated()));
            if (found.isEmpty()) {
                // Our own truck has its own reason: before V48 it fell through as "no agreement", which was the
                // wrong sentence for it - see UnpricedReason.OWN_FLEET_NOT_COSTABLE (debt D6).
                refusal = firstOf(refusal, ownFleet ? UnpricedReason.OWN_FLEET_NOT_COSTABLE
                        : UnpricedReason.NO_AGREEMENT_FOR_SOME_TRIP);
                continue;
            }
            Price price = found.get();
            priced++;
            if (ownFleet) {
                ownFleetCosted++;
            }
            if (price.incomplete()) {
                incomplete++;
            }
            if (currency == null) {
                currency = price.currency();
            } else if (!currency.equals(price.currency())) {
                refusal = firstOf(refusal, UnpricedReason.MIXED_CURRENCIES);
                continue;
            }
            total = total.add(price.amount());
        }

        // One trip without a price is enough to deny the total: what was summed over the rest would be the partial
        // total this refuses to report.
        return refusal == null ? ProposalPricing.of(total, currency, trips.size(), ownFleetCosted, incomplete)
                : new ProposalPricing(null, null, refusal, priced, trips.size(), ownFleetCosted, incomplete);
    }

    /**
     * What one trip costs, whether a carrier's price or our own cost.
     *
     * @param incomplete the carrier's price leaves out a charge that could not be calculated
     */
    private record Price(BigDecimal amount, String currency, boolean incomplete) {
    }

    private static UnpricedReason firstOf(UnpricedReason earlier, UnpricedReason found) {
        return earlier == null ? found : earlier;
    }

    /**
     * What our own truck costs to run this trip. Empty when no profile is configured for it, and also when there is
     * one and a component it charges for had no quantity: both leave the plan without a total, and neither becomes
     * zero.
     */
    private Optional<Price> ownFleetPrice(UUID companyId, PlanningInput input, ProposedTrip proposed) {
        return ownFleetCostingPort.costProposedTrip(companyId, proposed.vehicleId(), input.planningDate(),
                        distanceOf(input, proposed), dutyMinutesOf(input, proposed))
                .filter(TransportCostQuote::isCosted)
                .map(costed -> new Price(costed.amount(), costed.currency(), false));
    }

    /**
     * The run's driving and service minutes, or null when any leg of it is unknown.
     *
     * <p>The same arithmetic {@code PlanningEngineV2.sequence} uses for the shift check, so a day
     * the engine called fittable and a day it costed cannot disagree about how long it takes.
     *
     * <p>No reposition: a proposal is one day's plan built from a depot, and V47's frozen
     * reposition belongs to a work assignment that does not exist yet.
     */
    private static Long dutyMinutesOf(PlanningInput input, ProposedTrip proposed) {
        TravelMatrix travel = input.travel();
        long minutes = 0;
        UUID from = input.originOf(proposed.vehicleId());
        for (UUID stop : proposed.stopLocationIds()) {
            if (!travel.knows(from, stop)) {
                // Null and not a short sum, for exactly the reason distanceOf returns null: an hour
                // rate over legs nobody measured is a cost that looks calculated and is not.
                return null;
            }
            minutes += travel.travelMinutes(from, stop);
            minutes += input.serviceMinutesAt(stop);
            from = stop;
        }
        return minutes;
    }

    private Optional<CarrierQuote> quote(UUID companyId, PlanningInput input, ProposedTrip proposed,
            Map<UUID, VehicleCapacityReference> vehicles, Map<UUID, PlannableOrder> orders) {
        VehicleCapacityReference vehicle = vehicles.get(proposed.vehicleId());
        if (vehicle == null || vehicle.carrierId() == null) {
            // Own fleet, or a vehicle the snapshot no longer holds. A rate card is an agreement
            // with a carrier, and there is no agreement with yourself: own-fleet cost is an
            // internal-rate model this product does not have, and pricing it at zero would make a
            // plan that used it unbeatable.
            return Optional.empty();
        }

        List<PlannableOrder> carried = proposed.orderIds().stream()
                .map(orders::get)
                .filter(java.util.Objects::nonNull)
                .toList();
        if (carried.size() != proposed.orderIds().size()) {
            return Optional.empty();
        }

        // Re-stacked for this vehicle (ADR-022 section 5), as the shipment it becomes will be.
        CapacityLimits limits = CapacityLimits.of(vehicle);
        CostableTrip costable = new CostableTrip(
                // No trip id: this shipment does not exist yet, which is the whole point. Nothing
                // downstream looks one up - quoteWithKnownDistance is the overload that does not.
                null, companyId, null, input.planningDate(),
                vehicle.carrierId(), vehicle.vehicleTypeId(), input.originOf(proposed.vehicleId()), proposed.routeId(),
                sum(carried, PlannableOrder::totalWeightKg),
                // The planning volume (V62), as the ledger of a real trip sums it, so a proposal and
                // the shipment it becomes are priced on the same cubic metres (V63).
                sum(carried, order -> input.loadOn(order, order.ordered(), limits).volumeM3()),
                sum(carried, PlannableOrder::totalPallets),
                true,
                soleDestinationOf(proposed),
                proposed.stopLocationIds().size(),
                sum(carried, order -> input.loadOn(order, order.ordered(), limits).floorAreaM2()),
                vehicle.widthM(),
                vehicle.floorFillFactor());

        return quotationPort.quoteWithKnownDistance(companyId, costable, vehicle.carrierId(),
                distanceOf(input, proposed));
    }

    /**
     * The run's distance, or null when any leg of it is unknown.
     *
     * <p>Null and not a short sum. A per-kilometre charge over legs the matrix could not measure
     * would be a price that looks calculated and is not - the "do not invent the distance" rule
     * V30 states and V39 kept.
     */
    private static BigDecimal distanceOf(PlanningInput input, ProposedTrip proposed) {
        TravelMatrix travel = input.travel();
        BigDecimal total = BigDecimal.ZERO;
        UUID from = input.originOf(proposed.vehicleId());
        for (UUID stop : proposed.stopLocationIds()) {
            if (!travel.knows(from, stop)) {
                return null;
            }
            total = total.add(travel.distanceKm(from, stop));
            from = stop;
        }
        // The return leg, for the same reason TripRoutingService does not measure one: what a
        // carrier charges is stated by the rate card's own components, and inventing a leg back to
        // the depot here would price something the plan never claimed.
        return total;
    }

    /**
     * The one destination, or null when the shipment visits several.
     *
     * <p>Null for a multi-drop trip on purpose, exactly as {@link CostableTrip} requires: a lane is
     * one origin to one destination, and picking "the first stop" would price a four-drop shipment
     * against an agreement that was never about it.
     */
    private static UUID soleDestinationOf(ProposedTrip proposed) {
        Set<UUID> distinct = new HashSet<>(proposed.stopLocationIds());
        return distinct.size() == 1 ? distinct.iterator().next() : null;
    }

    private static BigDecimal sum(List<PlannableOrder> orders, Function<PlannableOrder, BigDecimal> field) {
        BigDecimal total = BigDecimal.ZERO;
        boolean any = false;
        for (PlannableOrder order : orders) {
            BigDecimal value = field.apply(order);
            if (value != null) {
                total = total.add(value);
                any = true;
            }
        }
        // Null when not one order declared it: a shipment nobody weighed is not a shipment weighing
        // nothing, and the per-kilo component must say so rather than charge for zero kilos.
        return any ? total : null;
    }
}
