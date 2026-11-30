package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.planning.application.KpiDailyRow;
import com.ebim.tms.planning.application.KpiFilter;
import com.ebim.tms.planning.application.KpiReportView;
import com.ebim.tms.planning.application.KpiService;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * "¿Cuántos pedidos entregamos ayer vs. la semana pasada?" - the operations KPI report
 * ({@link KpiService}) over a range: shipments, service (stops, windows, deliveries), orders,
 * incidents and, for ranges up to {@link #MAX_DAILY_DAYS} days, the day-by-day series. The cost,
 * settlement and finance blocks are left out: they have tools (and permissions) of their own.
 */
@Component
public class DeliveryKpisTool implements AskTool {

    static final int MAX_DAILY_DAYS = 31;

    private final KpiService kpiService;

    public DeliveryKpisTool(KpiService kpiService) {
        this.kpiService = kpiService;
    }

    @Override
    public AiToolDefinition definition() {
        Map<String, Object> properties = AskArgs.rangeProperties("the last 7 days");
        properties.put("includeDaily", AskArgs.booleanProperty("Include the day-by-day series (only for ranges of up to "
                + MAX_DAILY_DAYS + " days). Default true."));
        return new AiToolDefinition("delivery_kpis",
                "Operations KPIs over a date range (by planning day): trips run/completed/cancelled, on-time departure %, "
                        + "stops completed/failed, service-window compliance %, deliveries recorded/delivered/short/not "
                        + "attempted and delivery success %, orders received/planned, incidents; plus a daily series. "
                        + "Call this for volume and performance questions (how many deliveries, compare periods, trends). "
                        + "To compare two periods, call it once per period.",
                AskArgs.object(properties, List.of()));
    }

    @Override
    public Permission permission() {
        return Permission.MONITORING_TRANSPORT_READ;
    }

    @Override
    public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
        AskArgs args = new AskArgs(input);
        AskArgs.Range range = args.range(scope, 7);
        boolean includeDaily = args.bool("includeDaily", true) && range.days() <= MAX_DAILY_DAYS;

        KpiReportView report = kpiService.report(scope, new KpiFilter(range.from(), range.to()));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", report.from().toString());
        data.put("to", report.to().toString());
        data.put("days", report.days());
        data.put("shipments", report.shipments());
        data.put("service", report.service());
        data.put("orders", report.orders());
        data.put("incidents", report.exceptions());
        int rows = 1;
        if (includeDaily && report.daily() != null) {
            List<Map<String, Object>> daily = report.daily().stream().map(DeliveryKpisTool::day).toList();
            data.put("daily", daily);
            rows += daily.size();
        }
        return new AskToolOutput(data, rows, List.of(new AskView.Link("Reportes de operación",
                "/reporting?from=" + range.from() + "&to=" + range.to())));
    }

    private static Map<String, Object> day(KpiDailyRow row) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("date", row.date().toString());
        view.put("trips", row.trips());
        view.put("tripsCompleted", row.tripsCompleted());
        view.put("onTimeDeparturePercent", row.onTimeDeparturePercent());
        view.put("deliveriesRecorded", row.deliveriesRecorded());
        view.put("deliveriesDelivered", row.deliveriesDelivered());
        view.put("deliverySuccessPercent", row.deliverySuccessPercent());
        view.put("incidents", row.exceptions());
        return view;
    }
}
