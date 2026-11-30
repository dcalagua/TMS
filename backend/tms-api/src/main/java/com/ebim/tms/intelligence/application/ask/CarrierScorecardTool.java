package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.planning.application.CarrierScorecardService;
import com.ebim.tms.planning.application.CarrierScorecardView;
import com.ebim.tms.planning.application.KpiFilter;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * "¿Cuál transportista tuvo peor puntualidad este mes?" - the carrier scorecard
 * ({@link CarrierScorecardService}) over a range, sorted the way the question needs. Percentages
 * travel with the counts they were divided from, and a null percentage means "not measured", which
 * the model is told never to read as zero. The cost and invoice blocks appear only when the service
 * itself let the caller see them (its own finer permissions).
 */
@Component
public class CarrierScorecardTool implements AskTool {

    static final List<String> SORTS = List.of("WORST_ON_TIME_DEPARTURE", "WORST_IN_WINDOW", "WORST_DELIVERY_SUCCESS",
            "MOST_EXCEPTIONS", "MOST_TRIPS");

    private final CarrierScorecardService scorecardService;

    public CarrierScorecardTool(CarrierScorecardService scorecardService) {
        this.scorecardService = scorecardService;
    }

    @Override
    public AiToolDefinition definition() {
        Map<String, Object> properties = AskArgs.rangeProperties("the last 30 days");
        properties.put("sortBy", AskArgs.enumProperty("Row order. WORST_* put the lowest measured percentage first "
                + "(unmeasured last). Default MOST_TRIPS.", SORTS));
        properties.put("limit", AskArgs.integerProperty("Carriers to return, 1 to 20. Default 10."));
        return new AiToolDefinition("carrier_scorecard",
                "Carrier scorecard over a date range: per carrier (and own fleet) trips, on-time departure %, deliveries "
                        + "inside the service window %, delivery success %, incidents per 100 trips, and - if the user may "
                        + "see them - cost per trip and invoice discrepancy rate. Call this for questions comparing or "
                        + "ranking carriers: punctuality, reliability, best/worst carrier.",
                AskArgs.object(properties, List.of()));
    }

    @Override
    public Permission permission() {
        return Permission.MONITORING_TRANSPORT_READ;
    }

    @Override
    public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
        AskArgs args = new AskArgs(input);
        AskArgs.Range range = args.range(scope, 30);
        String sortBy = args.choice("sortBy", SORTS, "MOST_TRIPS");
        int limit = args.integer("limit", 1, 20, 10);

        CarrierScorecardView report = scorecardService.report(scope, new KpiFilter(range.from(), range.to()));
        List<CarrierScorecardView.CarrierRow> rows = report.carriers().stream()
                .sorted(order(sortBy))
                .limit(limit)
                .toList();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", report.from().toString());
        data.put("to", report.to().toString());
        data.put("sortedBy", sortBy);
        data.put("carriersTotal", report.carriers().size());
        data.put("tripsWithoutCarrier", report.unattributedTrips());
        data.put("carriers", rows.stream().map(row -> row(row, report)).toList());
        return new AskToolOutput(data, rows.size(), List.of(new AskView.Link("Ranking de transportistas",
                "/reporting/carriers?from=" + range.from() + "&to=" + range.to())));
    }

    static Comparator<CarrierScorecardView.CarrierRow> order(String sortBy) {
        return switch (sortBy) {
            case "WORST_ON_TIME_DEPARTURE" -> ascendingNullsLast(CarrierScorecardView.CarrierRow::onTimeDeparturePercent);
            case "WORST_IN_WINDOW" -> ascendingNullsLast(CarrierScorecardView.CarrierRow::inWindowPercent);
            case "WORST_DELIVERY_SUCCESS" -> ascendingNullsLast(CarrierScorecardView.CarrierRow::deliverySuccessPercent);
            case "MOST_EXCEPTIONS" -> Comparator.comparingLong(CarrierScorecardView.CarrierRow::exceptions).reversed();
            default -> Comparator.comparingLong(CarrierScorecardView.CarrierRow::trips).reversed();
        };
    }

    private static Comparator<CarrierScorecardView.CarrierRow> ascendingNullsLast(
            Function<CarrierScorecardView.CarrierRow, BigDecimal> percent) {
        return Comparator.comparing(percent, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private static Map<String, Object> row(CarrierScorecardView.CarrierRow row, CarrierScorecardView report) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("carrier", row.ownFleet() ? "Flota propia" : row.carrierName());
        view.put("carrierCode", row.carrierCode());
        view.put("trips", row.trips());
        view.put("tripsCancelled", row.tripsCancelled());
        view.put("tripsCompleted", row.tripsCompleted());
        view.put("departuresMeasured", row.departuresMeasured());
        view.put("departuresLate", row.departuresLate());
        view.put("onTimeDeparturePercent", row.onTimeDeparturePercent());
        view.put("serviceWindowsMeasured", row.serviceWindowsMeasured());
        view.put("serviceWindowsMissed", row.serviceWindowsMissed());
        view.put("inWindowPercent", row.inWindowPercent());
        view.put("deliveriesRecorded", row.deliveriesRecorded());
        view.put("deliveriesDelivered", row.deliveriesDelivered());
        view.put("deliveriesShort", row.deliveriesShort());
        view.put("deliveriesNotAttempted", row.deliveriesNotAttempted());
        view.put("deliverySuccessPercent", row.deliverySuccessPercent());
        view.put("incidents", row.exceptions());
        view.put("incidentsOpen", row.exceptionsOpen());
        view.put("incidentsPer100Trips", row.exceptionsPer100Trips());
        if (report.costVisible() && row.cost() != null) {
            view.put("cost", row.cost().stream().map(cost -> Map.of(
                    "currency", cost.currency(),
                    "tripsCosted", cost.tripsCosted(),
                    "amount", nz(cost.amount()),
                    "costPerTrip", nz(cost.costPerTrip()))).toList());
        }
        if (report.invoicesVisible() && row.invoices() != null) {
            view.put("invoices", row.invoices().stream().map(invoice -> Map.of(
                    "currency", invoice.currency(),
                    "invoices", invoice.invoices(),
                    "withDiscrepancy", invoice.withDiscrepancy(),
                    "amountObserved", nz(invoice.amountObserved()))).toList());
        }
        return view;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
