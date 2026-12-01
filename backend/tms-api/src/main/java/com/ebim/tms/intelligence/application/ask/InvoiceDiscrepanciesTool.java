package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.settlement.application.CarrierInvoiceSummaryView;
import com.ebim.tms.settlement.application.SettlementService;
import com.ebim.tms.settlement.domain.InvoiceStatus;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/**
 * "¿Qué facturas tienen diferencias abiertas?" - the freight audit queue
 * ({@link SettlementService#list}) narrowed to the invoices still waiting on a difference
 * ({@code DISCREPANCY}, {@code UNDER_REVIEW}). Invoice number, carrier, amounts billed vs expected;
 * no tax ids, no bank data.
 */
@Component
public class InvoiceDiscrepanciesTool implements AskTool {

    static final List<InvoiceStatus> OPEN = List.of(InvoiceStatus.DISCREPANCY, InvoiceStatus.UNDER_REVIEW);

    private final SettlementService settlementService;

    public InvoiceDiscrepanciesTool(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    @Override
    public AiToolDefinition definition() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("limit", AskArgs.integerProperty("Invoices to return, 1 to 20. Default 10."));
        return new AiToolDefinition("invoice_discrepancies",
                "Carrier freight invoices with open differences against what TMS expected (status DISCREPANCY or "
                        + "UNDER_REVIEW): invoice number, carrier, date, billed vs expected amount and the difference, "
                        + "with the total count and the sum of differences per currency. Call this for questions about "
                        + "invoice discrepancies, disputed or pending carrier invoices, or freight audit.",
                AskArgs.object(properties, List.of()));
    }

    @Override
    public Permission permission() {
        return Permission.SETTLEMENT_INVOICE_READ;
    }

    @Override
    public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
        int limit = new AskArgs(input).integer("limit", 1, 20, 10);
        PageResponse<CarrierInvoiceSummaryView> page = settlementService.list(scope, null, OPEN,
                new PageQuery(0, limit, null));

        Map<String, BigDecimal> differenceByCurrency = new TreeMap<>();
        List<Map<String, Object>> invoices = page.content().stream().map(invoice -> {
            if (invoice.differenceAmount() != null && invoice.currency() != null) {
                differenceByCurrency.merge(invoice.currency(), invoice.differenceAmount(), BigDecimal::add);
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("invoiceNumber", invoice.invoiceNumber());
            view.put("carrier", invoice.carrierName());
            view.put("invoiceDate", invoice.invoiceDate() == null ? null : invoice.invoiceDate().toString());
            view.put("status", invoice.status() == null ? null : invoice.status().name());
            view.put("currency", invoice.currency());
            // Billed and expected on the same basis (before taxes), as the match compared them; the document
            // total with taxes travels apart so the model never subtracts one from the other.
            view.put("billed", invoice.invoicedAmount() != null ? invoice.invoicedAmount() : invoice.totalAmount());
            view.put("expected", invoice.expectedAmount());
            view.put("documentTotalWithTaxes", invoice.totalAmount());
            view.put("difference", invoice.differenceAmount());
            view.put("dueDate", invoice.dueDate() == null ? null : invoice.dueDate().toString());
            return view;
        }).toList();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("openInvoicesTotal", page.totalElements());
        data.put("shown", invoices.size());
        data.put("differenceOfShownByCurrency", differenceByCurrency);
        data.put("invoices", invoices);
        return new AskToolOutput(data, invoices.size(),
                List.of(new AskView.Link("Liquidación de fletes", "/settlement")));
    }
}
