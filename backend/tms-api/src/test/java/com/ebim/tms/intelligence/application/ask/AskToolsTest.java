package com.ebim.tms.intelligence.application.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ebim.tms.fleet.application.FleetDocumentFilter;
import com.ebim.tms.fleet.application.FleetDocumentService;
import com.ebim.tms.fleet.application.FleetDocumentView;
import com.ebim.tms.intelligence.domain.AiToolCall;
import com.ebim.tms.orders.application.DeliverySurveyReportService;
import com.ebim.tms.orders.application.DeliverySurveySummaryView;
import com.ebim.tms.orders.application.OrderFilter;
import com.ebim.tms.orders.application.OrderService;
import com.ebim.tms.orders.application.OrderView;
import com.ebim.tms.planning.application.CarrierScorecardService;
import com.ebim.tms.planning.application.CarrierScorecardView;
import com.ebim.tms.planning.application.ControlTowerFilter;
import com.ebim.tms.planning.application.ControlTowerService;
import com.ebim.tms.planning.application.ControlTowerSummaryView;
import com.ebim.tms.planning.application.ControlTowerTripView;
import com.ebim.tms.planning.application.ControlTowerView;
import com.ebim.tms.planning.application.KpiFilter;
import com.ebim.tms.planning.application.KpiReportView;
import com.ebim.tms.planning.application.KpiService;
import com.ebim.tms.planning.application.LiveFleetService;
import com.ebim.tms.planning.application.LiveFleetView;
import com.ebim.tms.planning.application.TripView;
import com.ebim.tms.planning.domain.DepartureTimeliness;
import com.ebim.tms.settlement.application.CarrierInvoiceSummaryView;
import com.ebim.tms.settlement.application.CostToServeReportService;
import com.ebim.tms.settlement.application.CostToServeView;
import com.ebim.tms.settlement.application.SettlementService;
import com.ebim.tms.settlement.application.port.CostToServeQueriesPort.GroupBy;
import com.ebim.tms.settlement.domain.tax.DocumentKind;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.reference.FleetDocumentStatus;
import com.ebim.tms.shared.reference.FleetDocumentSubject;
import com.ebim.tms.shared.reference.FleetDocumentType;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import com.ebim.tms.shared.settings.CostAllocationBasis;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each «Pregúntale al TMS» tool: its permission, that it reads through the owning service with the
 * request's own scope (never a company from the model), its bounds, and what it does not send.
 */
class AskToolsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "ORG", "Org", EnumSet.allOf(Permission.class));
    private static final LocalDate TODAY = SCOPE.today();

    private static String json(AskToolOutput output) {
        return JSON.writeValueAsString(output.data());
    }

    private static Map<String, Object> range(LocalDate from, LocalDate to) {
        return Map.of("from", from.toString(), "to", to.toString());
    }

    @Nested
    class Toolbox {

        @Test
        @DisplayName("every tool: a distinct name, a closed strict-ready schema, the expected permission")
        void registry() {
            List<AskTool> tools = allTools();
            assertThat(tools).extracting(AskTool::name).doesNotHaveDuplicates().containsExactly("trips_status",
                    "carrier_scorecard", "cost_to_serve", "invoice_discrepancies", "delivery_kpis",
                    "fleet_document_expiries", "delivery_satisfaction", "order_lookup");
            assertThat(tools).extracting(AskTool::permission).containsExactly(Permission.MONITORING_TRANSPORT_READ,
                    Permission.MONITORING_TRANSPORT_READ, Permission.SETTLEMENT_COST_ALLOCATION_READ,
                    Permission.SETTLEMENT_INVOICE_READ, Permission.MONITORING_TRANSPORT_READ,
                    Permission.FLEET_DOCUMENT_READ, Permission.ORDERS_ORDER_READ, Permission.ORDERS_ORDER_READ);
            assertThat(tools).allSatisfy(tool -> {
                assertThat(tool.definition().inputSchema()).containsEntry("additionalProperties", false);
                // Strict tool schemas carry no numeric/length keywords; bounds are enforced in Java.
                assertThat(JSON.writeValueAsString(tool.definition().inputSchema()))
                        .doesNotContain("minimum", "maximum", "minLength", "maxLength");
            });
        }

        @Test
        @DisplayName("only the tools of the families the caller may read are offered")
        void availableByPermission() {
            AskToolbox toolbox = new AskToolbox(allTools(), JSON);
            CompanyScope financeOnly = new CompanyScope(SCOPE.companyId(), "C1", "Company", "America/Lima",
                    UUID.randomUUID(), "ORG", "Org", Set.of(Permission.INTELLIGENCE_COPILOT_READ,
                            Permission.SETTLEMENT_INVOICE_READ));
            assertThat(toolbox.available(financeOnly)).extracting(AskTool::name)
                    .containsExactly("invoice_discrepancies");
        }

        @Test
        @DisplayName("a tool named by the model without the permission is refused and its service never called")
        void runChecksPermissionAgain() {
            SettlementService settlement = mock(SettlementService.class);
            AskToolbox toolbox = new AskToolbox(List.of(new InvoiceDiscrepanciesTool(settlement)), JSON);
            CompanyScope noInvoices = new CompanyScope(SCOPE.companyId(), "C1", "Company", "America/Lima",
                    UUID.randomUUID(), "ORG", "Org", Set.of(Permission.INTELLIGENCE_COPILOT_READ));

            AskToolbox.Execution execution = toolbox.run(noInvoices,
                    new AiToolCall("c1", "invoice_discrepancies", Map.of()));

            assertThat(execution.result().error()).isTrue();
            assertThat(execution.result().content()).contains("settlement.invoice:read");
            assertThat(execution.links()).isEmpty();
            verifyNoInteractions(settlement);
        }

        @Test
        @DisplayName("a service failure becomes an error result naming no data")
        void failureIsErrorResult() {
            SettlementService settlement = mock(SettlementService.class);
            when(settlement.list(any(), any(), any(), any())).thenThrow(new IllegalStateException("db down: secret"));
            AskToolbox toolbox = new AskToolbox(List.of(new InvoiceDiscrepanciesTool(settlement)), JSON);

            AskToolbox.Execution execution = toolbox.run(SCOPE, new AiToolCall("c1", "invoice_discrepancies", Map.of()));

            assertThat(execution.result().error()).isTrue();
            assertThat(execution.result().content()).doesNotContain("secret");
        }
    }

    @Nested
    class Bounds {

        @Test
        @DisplayName("a range longer than 92 days is refused before any service is called")
        void rangeCap() {
            KpiService kpis = mock(KpiService.class);
            DeliveryKpisTool tool = new DeliveryKpisTool(kpis);
            assertThatThrownBy(() -> tool.execute(SCOPE, range(TODAY.minusDays(92), TODAY)))
                    .isInstanceOf(AskToolException.class).hasMessageContaining("92");
            assertThatThrownBy(() -> tool.execute(SCOPE, range(TODAY, TODAY.minusDays(1))))
                    .isInstanceOf(AskToolException.class);
            assertThatThrownBy(() -> tool.execute(SCOPE, Map.of("from", "01/11/2026")))
                    .isInstanceOf(AskToolException.class).hasMessageContaining("YYYY-MM-DD");
            assertThatThrownBy(() -> tool.execute(SCOPE, Map.of("from", "1990-01-01", "to", "1990-01-31")))
                    .isInstanceOf(AskToolException.class);
            verifyNoInteractions(kpis);
        }

        @Test
        @DisplayName("enums and lengths are re-checked; limits are clamped")
        void otherBounds() {
            assertThatThrownBy(() -> new CostToServeTool(mock(CostToServeReportService.class))
                    .execute(SCOPE, Map.of("groupBy", "SALARY"))).isInstanceOf(AskToolException.class);
            assertThatThrownBy(() -> new OrderLookupTool(mock(OrderService.class))
                    .execute(SCOPE, Map.of("orderNumber", "4"))).isInstanceOf(AskToolException.class);
            assertThat(new AskArgs(Map.of("limit", 5000)).integer("limit", 1, 20, 10)).isEqualTo(20);
            assertThat(new AskArgs(Map.of("limit", -3)).integer("limit", 1, 20, 10)).isEqualTo(1);
        }
    }

    @Nested
    class Reads {

        @Test
        @DisplayName("trips_status: control tower with the request's scope; problem trips only; no driver or plate")
        void tripsStatus() {
            ControlTowerService tower = mock(ControlTowerService.class);
            LiveFleetService live = mock(LiveFleetService.class);
            ControlTowerView view = mock(ControlTowerView.class);
            when(view.summary()).thenReturn(mock(ControlTowerSummaryView.class));
            when(view.openExceptions()).thenReturn(List.of());
            when(view.outstandingStops()).thenReturn(List.of());
            when(tower.overview(eq(SCOPE), any())).thenReturn(view);
            ControlTowerTripView late = row("SH-LATE", DepartureTimeliness.LATE, 45L);
            ControlTowerTripView fine = row("SH-OK", DepartureTimeliness.ON_TIME, 0L);
            when(tower.board(eq(SCOPE), any(), any())).thenReturn(new PageResponse<>(List.of(late, fine), 0, 100, 2));
            LiveFleetView fleet = mock(LiveFleetView.class);
            when(fleet.totals()).thenReturn(new LiveFleetView.Totals(1, 1, 0, 0, 0, 0));
            when(fleet.vehicles()).thenReturn(List.of());
            when(live.fleet(SCOPE)).thenReturn(fleet);

            AskToolOutput output = new TripsStatusTool(tower, live).execute(SCOPE, Map.of());

            ArgumentCaptor<ControlTowerFilter> filter = ArgumentCaptor.forClass(ControlTowerFilter.class);
            verify(tower).overview(eq(SCOPE), filter.capture());
            assertThat(filter.getValue().date()).isEqualTo(TODAY);
            String json = json(output);
            assertThat(json).contains("SH-LATE").doesNotContain("SH-OK").doesNotContain("Juan Pérez")
                    .doesNotContain("ABC-123").contains("\"departureDelayMinutes\":45").contains("liveFleet");
            assertThat(output.links()).extracting(AskView.Link::path).contains("/control-tower?date=" + TODAY,
                    "/live-map");
        }

        private ControlTowerTripView row(String shipment, DepartureTimeliness departure, Long delay) {
            TripView trip = mock(TripView.class);
            when(trip.id()).thenReturn(UUID.randomUUID());
            when(trip.shipmentNumber()).thenReturn(shipment);
            when(trip.carrierName()).thenReturn("Transportes Sur");
            when(trip.driverName()).thenReturn("Juan Pérez");
            when(trip.vehicleLicensePlate()).thenReturn("ABC-123");
            return new ControlTowerTripView(trip, departure, delay, 5, 2, 0, 3, null, 0);
        }

        @Test
        @DisplayName("carrier_scorecard: worst punctuality first, unmeasured last, range passed through")
        void scorecard() {
            CarrierScorecardService service = mock(CarrierScorecardService.class);
            CarrierScorecardView report = new CarrierScorecardView(TODAY.minusDays(29), TODAY, 30, null, false, false,
                    false, false, 0, List.of(carrier("A", new BigDecimal("95.0")), carrier("B", new BigDecimal("60.0")),
                            carrier("C", null)));
            when(service.report(eq(SCOPE), any())).thenReturn(report);

            AskToolOutput output = new CarrierScorecardTool(service).execute(SCOPE,
                    Map.of("from", TODAY.minusDays(29).toString(), "sortBy", "WORST_ON_TIME_DEPARTURE"));

            verify(service).report(SCOPE, new KpiFilter(TODAY.minusDays(29), TODAY.minusDays(29).plusDays(29)));
            String json = json(output);
            assertThat(json.indexOf("Carrier B")).isLessThan(json.indexOf("Carrier A"));
            assertThat(json.indexOf("Carrier A")).isLessThan(json.indexOf("Carrier C"));
            assertThat(json).doesNotContain("\"cost\"");
        }

        private CarrierScorecardView.CarrierRow carrier(String code, BigDecimal onTime) {
            return new CarrierScorecardView.CarrierRow(code, UUID.randomUUID(), false, code, "Carrier " + code, 10, 0,
                    10, 10, 10, 2, onTime, 20, 20, 1, new BigDecimal("95"), 20, 19, 1, 0, new BigDecimal("95"), 1, 0,
                    new BigDecimal("10"), null, null, null, null);
        }

        @Test
        @DisplayName("cost_to_serve: grouping by name, search narrows, no margin")
        void costToServe() {
            CostToServeReportService service = mock(CostToServeReportService.class);
            when(service.report(eq(SCOPE), any(LocalDate.class), any(LocalDate.class), anyString()))
                    .thenReturn(new CostToServeView(TODAY.minusDays(29), TODAY, GroupBy.CUSTOMER,
                            CostAllocationBasis.WEIGHT, false, "", List.of(),
                            List.of(group("Supermercados Lima", "900.00"), group("Farmacia Norte", "100.00"))));

            AskToolOutput output = new CostToServeTool(service).execute(SCOPE, Map.of("search", "supermercados"));

            verify(service).report(eq(SCOPE), any(LocalDate.class), any(LocalDate.class), eq("CUSTOMER"));
            assertThat(json(output)).contains("Supermercados Lima").doesNotContain("Farmacia Norte")
                    .contains("\"marginAvailable\":false");
            assertThat(output.rowCount()).isEqualTo(1);
        }

        private CostToServeView.Group group(String label, String cost) {
            return new CostToServeView.Group(label, label, "PEN", 2, 4, 0, new BigDecimal(cost), BigDecimal.TEN,
                    BigDecimal.ONE, null, null, null);
        }

        @Test
        @DisplayName("invoice_discrepancies: the open statuses only, bounded page, request scope")
        void invoices() {
            SettlementService service = mock(SettlementService.class);
            CarrierInvoiceSummaryView invoice = new CarrierInvoiceSummaryView(UUID.randomUUID(), UUID.randomUUID(),
                    "Transportes Sur", "F001-9", TODAY, "PEN", new BigDecimal("1800"), null, null,
                    new BigDecimal("1450"), new BigDecimal("350"), 1, DocumentKind.INVOICE, null, null, null,
                    new BigDecimal("1525.42"));
            when(service.list(eq(SCOPE), isNull(), eq(InvoiceDiscrepanciesTool.OPEN), any()))
                    .thenReturn(new PageResponse<>(List.of(invoice), 0, 10, 1));

            AskToolOutput output = new InvoiceDiscrepanciesTool(service).execute(SCOPE, Map.of("limit", 99));

            ArgumentCaptor<PageQuery> page = ArgumentCaptor.forClass(PageQuery.class);
            verify(service).list(eq(SCOPE), isNull(), eq(InvoiceDiscrepanciesTool.OPEN), page.capture());
            assertThat(page.getValue().size()).isEqualTo(20);
            assertThat(json(output)).contains("F001-9").contains("\"PEN\":350")
                    // billed and expected on the same basis (before taxes); the total with taxes apart
                    .contains("\"billed\":1525.42").contains("\"documentTotalWithTaxes\":1800");
        }

        @Test
        @DisplayName("delivery_kpis: report for the asked days; daily series included up to 31 days")
        void kpis() {
            KpiService service = mock(KpiService.class);
            KpiReportView report = mock(KpiReportView.class);
            when(report.from()).thenReturn(TODAY.minusDays(1));
            when(report.to()).thenReturn(TODAY.minusDays(1));
            when(report.daily()).thenReturn(List.of());
            when(service.report(eq(SCOPE), any())).thenReturn(report);

            new DeliveryKpisTool(service).execute(SCOPE, range(TODAY.minusDays(1), TODAY.minusDays(1)));

            verify(service).report(SCOPE, new KpiFilter(TODAY.minusDays(1), TODAY.minusDays(1)));
        }

        @Test
        @DisplayName("fleet_document_expiries: within N days, by code, never the person's name")
        void fleetDocuments() {
            FleetDocumentService service = mock(FleetDocumentService.class);
            when(service.list(eq(SCOPE), any(FleetDocumentFilter.class), any())).thenReturn(new PageResponse<>(List.of(
                    document("DRV-01", -2), document("VEH-07", 3), document("VEH-09", 40)), 0, 200, 3));

            AskToolOutput output = new FleetDocumentExpiriesTool(service).execute(SCOPE, Map.of("withinDays", 7));

            String json = json(output);
            assertThat(json).contains("DRV-01", "VEH-07").doesNotContain("VEH-09").doesNotContain("María López");
            assertThat(json).contains("\"expiredCount\":1").contains("\"expiringCount\":1");
        }

        private FleetDocumentView document(String code, long days) {
            return new FleetDocumentView(UUID.randomUUID(), FleetDocumentSubject.DRIVER, UUID.randomUUID(), code,
                    "María López", FleetDocumentType.MEDICAL_CERTIFICATE, "N-1", "Issuer", null, TODAY.plusDays(days),
                    "note", true, days < 0 ? FleetDocumentStatus.EXPIRED : FleetDocumentStatus.EXPIRING_SOON, days, true,
                    null, null, null, 0);
        }

        @Test
        @DisplayName("delivery_satisfaction: figures and low-rated order numbers, never the comments")
        void satisfaction() {
            DeliverySurveyReportService service = mock(DeliverySurveyReportService.class);
            when(service.summary(eq(SCOPE), any(), any())).thenReturn(DeliverySurveySummaryView.of(
                    Map.of(5, 3L, 2, 1L), List.of(new DeliverySurveySummaryView.Recent(UUID.randomUUID(), "ORD-7", 2,
                            "El chofer Pedro llamó al 999888777", null))));

            String json = json(new DeliverySatisfactionTool(service).execute(SCOPE, Map.of()));

            assertThat(json).contains("ORD-7").contains("\"averageRating\":4.3").doesNotContain("999888777")
                    .doesNotContain("Pedro");
        }

        @Test
        @DisplayName("order_lookup: searches by number with the request's scope")
        void orders() {
            OrderService service = mock(OrderService.class);
            OrderView order = mock(OrderView.class);
            when(order.orderNumber()).thenReturn("ORD-4501");
            when(service.list(eq(SCOPE), any(OrderFilter.class), any())).thenReturn(new PageResponse<>(List.of(order),
                    0, 5, 1));

            AskToolOutput output = new OrderLookupTool(service).execute(SCOPE, Map.of("orderNumber", "4501"));

            ArgumentCaptor<OrderFilter> filter = ArgumentCaptor.forClass(OrderFilter.class);
            verify(service).list(eq(SCOPE), filter.capture(), any());
            assertThat(filter.getValue().orderNumber()).isEqualTo("4501");
            assertThat(json(output)).contains("ORD-4501");
            assertThat(output.links()).extracting(AskView.Link::path).containsExactly("/orders?orderNumber=4501");
        }
    }

    private static List<AskTool> allTools() {
        return List.of(new TripsStatusTool(mock(ControlTowerService.class), mock(LiveFleetService.class)),
                new CarrierScorecardTool(mock(CarrierScorecardService.class)),
                new CostToServeTool(mock(CostToServeReportService.class)),
                new InvoiceDiscrepanciesTool(mock(SettlementService.class)),
                new DeliveryKpisTool(mock(KpiService.class)),
                new FleetDocumentExpiriesTool(mock(FleetDocumentService.class)),
                new DeliverySatisfactionTool(mock(DeliverySurveyReportService.class)),
                new OrderLookupTool(mock(OrderService.class)));
    }
}
