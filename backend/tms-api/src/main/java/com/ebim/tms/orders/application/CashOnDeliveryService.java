package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.OrderCashOnDeliveryStorePort;
import com.ebim.tms.orders.application.port.TransportOrderStorePort;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.CashCollectionLookupPort;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What an order asks to be collected on delivery (V93, ADR-041 section 1): set by the office or sent
 * with the order by the ERP, read by the driver at the door and by the «Cobranza en ruta» report.
 *
 * <p><b>A record, not a charge</b> (D-01): TMS issues no invoice and moves no money. The amount is the
 * figure the driver should come back with; what was actually collected lives in planning
 * ({@code tms.cod_collection}) and is compared with it.
 *
 * <p>The terms may be changed at any time but on a cancelled order - including after the delivery,
 * because an amount typed wrong is corrected where it was typed, and the report then shows the
 * difference against the right figure. Every change is audited on the order with the previous values.
 */
@Service
public class CashOnDeliveryService {

    static final int MAX_NOTES = 500;
    /** Twelve integer digits and two decimals: {@code numeric(14,2)}. */
    static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999.99");

    private final OrderCashOnDeliveryStorePort store;
    private final TransportOrderStorePort orders;
    private final AuditRecorder audit;
    private final AuditActorProvider actors;
    /** V98 (E14): whether the order already has collections, which fixes the terms' currency. */
    private final org.springframework.beans.factory.ObjectProvider<CashCollectionLookupPort> collections;

    public CashOnDeliveryService(OrderCashOnDeliveryStorePort store, TransportOrderStorePort orders,
            AuditRecorder audit, AuditActorProvider actors,
            org.springframework.beans.factory.ObjectProvider<CashCollectionLookupPort> collections) {
        this.store = store;
        this.orders = orders;
        this.audit = audit;
        this.actors = actors;
        // Resolved on use: planning answers the port and itself asks orders for the terms.
        this.collections = collections;
    }

    /**
     * What the office or the ERP sends.
     *
     * @param acceptedMethods method codes; at least one, duplicates ignored
     */
    public record CashOnDeliveryRequest(String currency, BigDecimal amount, List<String> acceptedMethods,
            String notes) {
    }

    /** The terms as the screens read them. */
    @DeclaredNullability
    public record CashOnDeliveryView(UUID orderId, String currency, BigDecimal amount,
            List<CashPaymentMethod> acceptedMethods, Source source, @Nullable String notes, long version,
            OffsetDateTime updatedAt) {
    }

    /** Where the terms came from: typed in TMS, or sent with the order. */
    public enum Source {
        OFFICE,
        INTEGRATION
    }

    @Transactional(readOnly = true)
    public Optional<CashOnDeliveryView> find(CompanyScope scope, UUID orderId) {
        requireOrder(scope, orderId);
        return store.find(scope.companyId(), orderId).map(CashOnDeliveryService::toView);
    }

    @Transactional
    public CashOnDeliveryView set(CompanyScope scope, UUID orderId, CashOnDeliveryRequest request, Source source) {
        return apply(scope, orderId, request, source).view();
    }

    /** What {@link #apply} did: the terms now, and whether anything changed (V98, E16). */
    public record Applied(CashOnDeliveryView view, boolean changed) {
    }

    /**
     * {@link #set}, saying whether it changed anything - so the ERP's upsert that changes only the
     * {@code cashOnDelivery} block answers {@code UPDATED}, not {@code UNCHANGED} (E16).
     *
     * <p>The currency is fixed once anything was collected for the order (E14): the ledger holds amounts in
     * it, and TMS converts nothing. Correct the collections first (or remove them with corrections).
     */
    @Transactional
    public Applied apply(CompanyScope scope, UUID orderId, CashOnDeliveryRequest request, Source source) {
        TransportOrder order = requireOrder(scope, orderId);
        if (order.status() == OrderStatus.CANCELLED) {
            throw new ConflictException("Order " + order.orderNumber() + " is cancelled: there is nothing to collect.");
        }
        Terms terms = validate(request);
        Optional<OrderCashOnDeliveryStorePort.Row> previous = store.find(scope.companyId(), orderId);
        if (previous.isPresent() && same(previous.get(), terms)) {
            return new Applied(toView(previous.get()), false);
        }
        if (previous.isPresent() && !previous.get().currency().equals(terms.currency())
                && anyCollection(orderId, scope.companyId())) {
            throw new ConflictException("Order " + order.orderNumber() + " already has collections in "
                    + previous.get().currency() + ": its currency cannot change. TMS converts no currency.");
        }
        OrderCashOnDeliveryStorePort.Row saved = store.upsert(scope.companyId(), orderId, terms.currency(),
                terms.amount(), terms.methods(), source.name(), terms.notes(), actors.writerAppUserId());

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("orderNumber", order.orderNumber());
        detail.put("currency", saved.currency());
        detail.put("amount", saved.amount().toPlainString());
        detail.put("acceptedMethods", saved.acceptedMethods().stream().map(Enum::name).toList());
        detail.put("source", source.name());
        previous.ifPresent(before -> {
            detail.put("previousCurrency", before.currency());
            detail.put("previousAmount", before.amount().toPlainString());
            detail.put("previousAcceptedMethods", before.acceptedMethods().stream().map(Enum::name).toList());
        });
        audit.record(scope, AuditAggregateType.TRANSPORT_ORDER, orderId, AuditAction.COD_EXPECTATION_SET, detail);
        return new Applied(toView(saved), true);
    }

    @Transactional
    public void remove(CompanyScope scope, UUID orderId) {
        TransportOrder order = requireOrder(scope, orderId);
        Optional<OrderCashOnDeliveryStorePort.Row> previous = store.find(scope.companyId(), orderId);
        if (previous.isEmpty()) {
            return;
        }
        store.delete(scope.companyId(), orderId);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("orderNumber", order.orderNumber());
        detail.put("previousCurrency", previous.get().currency());
        detail.put("previousAmount", previous.get().amount().toPlainString());
        audit.record(scope, AuditAggregateType.TRANSPORT_ORDER, orderId, AuditAction.COD_EXPECTATION_REMOVED, detail);
    }

    private boolean anyCollection(UUID orderId, UUID companyId) {
        CashCollectionLookupPort port = collections.getIfAvailable();
        return port != null && port.anyCollectionFor(orderId, companyId);
    }

    private TransportOrder requireOrder(CompanyScope scope, UUID orderId) {
        return orders.findByIdAndCompanyId(orderId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
    }

    /** The request, checked and normalised. */
    record Terms(String currency, BigDecimal amount, List<CashPaymentMethod> methods, String notes) {
    }

    static Terms validate(CashOnDeliveryRequest request) {
        if (request == null) {
            throw new InvalidRequestException("The cash-on-delivery terms are required.");
        }
        String currency = request.currency() == null ? null : request.currency().trim().toUpperCase(Locale.ROOT);
        if (currency == null || !currency.matches("[A-Z]{3}")) {
            throw new InvalidRequestException("currency must be an ISO 4217 code such as PEN or USD.");
        }
        try {
            Currency.getInstance(currency);
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("currency " + currency + " is not an ISO 4217 code.");
        }
        BigDecimal amount = request.amount();
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidRequestException("amount must be greater than zero.");
        }
        if (amount.scale() > 2 && amount.stripTrailingZeros().scale() > 2) {
            throw new InvalidRequestException("amount takes at most two decimals.");
        }
        amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidRequestException("amount is too large.");
        }
        if (request.acceptedMethods() == null || request.acceptedMethods().isEmpty()) {
            throw new InvalidRequestException("acceptedMethods must name at least one method.");
        }
        LinkedHashSet<CashPaymentMethod> methods = new LinkedHashSet<>();
        for (String raw : request.acceptedMethods()) {
            try {
                methods.add(CashPaymentMethod.valueOf(raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException unknown) {
                throw new InvalidRequestException("acceptedMethods takes CASH, TRANSFER, YAPE_PLIN, CHECK or CREDIT.");
            }
        }
        String notes = request.notes() == null || request.notes().isBlank() ? null : request.notes().trim();
        if (notes != null && notes.length() > MAX_NOTES) {
            throw new InvalidRequestException("notes must be at most " + MAX_NOTES + " characters.");
        }
        return new Terms(currency, amount, new ArrayList<>(methods), notes);
    }

    private static boolean same(OrderCashOnDeliveryStorePort.Row row, Terms terms) {
        return row.currency().equals(terms.currency()) && row.amount().compareTo(terms.amount()) == 0
                && row.acceptedMethods().equals(terms.methods())
                && java.util.Objects.equals(row.notes(), terms.notes());
    }

    static CashOnDeliveryView toView(OrderCashOnDeliveryStorePort.Row row) {
        return new CashOnDeliveryView(row.orderId(), row.currency(), row.amount(), row.acceptedMethods(),
                Source.valueOf(row.source()), row.notes(), row.version(), row.updatedAt());
    }
}
