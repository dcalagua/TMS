package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.domain.AiToolDefinition;
import com.ebim.tms.settlement.application.CostToServeReportService;
import com.ebim.tms.settlement.application.CostToServeView;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * "¿Cuánto me costó atender a &lt;cliente&gt; en noviembre?" - the cost-to-serve report
 * ({@link CostToServeReportService}, ADR-026) grouped by customer, destination or route, optionally
 * narrowed to the groups whose name contains a text. Money stays per currency and there is no
 * margin (TMS has no sales tariff): the data says so and the prompt repeats it.
 */
@Component
public class CostToServeTool implements AskTool {

    static final List<String> GROUPINGS = List.of("CUSTOMER", "DESTINATION", "ROUTE");

    private final CostToServeReportService reportService;

    public CostToServeTool(CostToServeReportService reportService) {
        this.reportService = reportService;
    }

    @Override
    public AiToolDefinition definition() {
        Map<String, Object> properties = AskArgs.rangeProperties("the last 30 days");
        properties.put("groupBy", AskArgs.enumProperty("How to group the cost. Default CUSTOMER.", GROUPINGS));
        properties.put("search", AskArgs.stringProperty("Optional part of the customer, destination or route name to "
                + "keep only matching groups (case-insensitive), 2 to 80 characters."));
        properties.put("limit", AskArgs.integerProperty("Groups to return, 1 to 20, most expensive first. Default 10."));
        return new AiToolDefinition("cost_to_serve",
                "Freight cost to serve over a date range, allocated from trips to orders and grouped by customer, "
                        + "destination or route: cost, orders, trips, cost per order / kg / m3, per currency. No margin or "
                        + "revenue exists. Call this for questions about how much it cost to serve a customer, a "
                        + "destination or a route, or which ones are most expensive.",
                AskArgs.object(properties, List.of()));
    }

    @Override
    public Permission permission() {
        return Permission.SETTLEMENT_COST_ALLOCATION_READ;
    }

    @Override
    public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
        AskArgs args = new AskArgs(input);
        AskArgs.Range range = args.range(scope, 30);
        String groupBy = args.choice("groupBy", GROUPINGS, "CUSTOMER");
        String search = args.text("search", 0, 80);
        if (search != null && search.length() < 2) {
            throw new AskToolException("'search' must have 2 to 80 characters.");
        }
        int limit = args.integer("limit", 1, 20, 10);

        CostToServeView report = reportService.report(scope, range.from(), range.to(), groupBy);
        String needle = search == null ? null : search.toLowerCase(Locale.ROOT);
        List<CostToServeView.Group> matching = report.groups().stream()
                .filter(group -> needle == null
                        || (group.label() != null && group.label().toLowerCase(Locale.ROOT).contains(needle)))
                .sorted(Comparator.comparing(CostToServeView.Group::cost,
                        Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder())).reversed())
                .toList();
        List<Map<String, Object>> groups = matching.stream().limit(limit).map(CostToServeTool::group).toList();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", report.from().toString());
        data.put("to", report.to().toString());
        data.put("groupBy", report.groupBy().name());
        data.put("allocationBasis", report.basis().name());
        data.put("marginAvailable", false);
        data.put("note", "Cost only: TMS has no sales tariff, so there is no revenue or margin.");
        data.put("search", search);
        data.put("totals", report.totals().stream().map(total -> Map.of(
                "currency", total.currency(),
                "trips", total.trips(),
                "cost", total.cost(),
                "allocated", total.allocated(),
                "unallocatedOrders", total.unallocatedOrders())).toList());
        data.put("groupsMatching", matching.size());
        data.put("groups", groups);
        return new AskToolOutput(data, groups.size(), List.of(new AskView.Link("Costo por servir",
                "/settlement/cost-to-serve?from=" + range.from() + "&to=" + range.to() + "&groupBy=" + groupBy)));
    }

    private static Map<String, Object> group(CostToServeView.Group group) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("name", group.label() == null ? "(sin asignar)" : group.label());
        view.put("currency", group.currency());
        view.put("cost", group.cost());
        view.put("orders", group.orders());
        view.put("trips", group.trips());
        view.put("unallocatedOrders", group.unallocatedOrders());
        view.put("weightKg", group.weightKg());
        view.put("costPerOrder", group.costPerOrder());
        view.put("costPerKg", group.costPerKg());
        view.put("costPerM3", group.costPerM3());
        return view;
    }
}
