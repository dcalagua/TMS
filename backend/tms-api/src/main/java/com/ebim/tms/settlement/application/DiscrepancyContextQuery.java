package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.application.port.FreightDiscrepancyStorePort;
import com.ebim.tms.settlement.domain.FreightDiscrepancy;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.reference.TripCostLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads one discrepancy in context, for explaining it (ADR-035, IA-3). The settlement module's own
 * read, so the explainer never reaches into this module's tables: it asks here, under the same
 * company predicate and RLS as the invoice workspace.
 */
@Service
public class DiscrepancyContextQuery {

    private final FreightDiscrepancyStorePort discrepancyStore;
    private final SettlementService settlementService;
    private final TripCostLookupPort tripCostLookupPort;

    public DiscrepancyContextQuery(FreightDiscrepancyStorePort discrepancyStore,
            SettlementService settlementService, TripCostLookupPort tripCostLookupPort) {
        this.discrepancyStore = discrepancyStore;
        this.settlementService = settlementService;
        this.tripCostLookupPort = tripCostLookupPort;
    }

    @Transactional(readOnly = true)
    public DiscrepancyContextView context(CompanyScope scope, UUID discrepancyId) {
        FreightDiscrepancy discrepancy = discrepancyStore.findByIdAndCompanyId(discrepancyId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Discrepancy not found."));
        CarrierInvoiceView invoice = settlementService.get(scope, discrepancy.carrierInvoiceId());

        CarrierInvoiceView.LineView line = discrepancy.invoiceLineId() == null ? null
                : invoice.lines().stream().filter(candidate -> discrepancy.invoiceLineId().equals(candidate.id()))
                        .findFirst().orElse(null);

        Map<String, java.math.BigDecimal> components = Map.of();
        String rateCurrency = null;
        if (line != null && line.tripId() != null) {
            TripCostLookupPort.TripCostSummary cost = tripCostLookupPort
                    .findCosts(java.util.List.of(line.tripId()), scope.companyId()).get(line.tripId());
            if (cost != null) {
                components = cost.estimatedComponents();
                rateCurrency = cost.currency();
            }
        }

        int otherOpen = (int) invoice.discrepancies().stream()
                .filter(other -> other.status() == FreightDiscrepancy.Status.OPEN && !other.id().equals(discrepancyId))
                .count();

        CarrierInvoiceView.FiscalView fiscal = invoice.fiscal();
        DiscrepancyContextView.InvoiceFacts facts = new DiscrepancyContextView.InvoiceFacts(
                invoice.id(), invoice.invoiceNumber(), invoice.currency(), invoice.totalAmount(),
                invoice.status() == null ? null : invoice.status().name(), invoice.lines().size(),
                fiscal == null ? null : fiscal.fiscalCountry(),
                fiscal == null || fiscal.regime() == null ? null : fiscal.regime().name(),
                fiscal == null ? null : fiscal.vatLabel(), fiscal == null ? null : fiscal.subtotalAmount(),
                fiscal == null ? null : fiscal.taxRate(), fiscal == null ? null : fiscal.taxAmount(),
                fiscal == null ? null : fiscal.withholdingTotalAmount());

        return new DiscrepancyContextView(discrepancy.id(), discrepancy.type(), discrepancy.status(),
                discrepancy.expectedAmount(), discrepancy.invoicedAmount(), discrepancy.differenceAmount(),
                discrepancy.detail(), facts, line, invoice.match(), components, rateCurrency, otherOpen);
    }
}
