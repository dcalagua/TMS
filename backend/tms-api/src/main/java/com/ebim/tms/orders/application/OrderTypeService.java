package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.OrderTypeStorePort;
import com.ebim.tms.orders.domain.OrderType;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The company's order types (V94, ADR-042): the master, and the one rule every order path shares -
 * a named type must exist and be active in the company, or the order is refused.
 */
@Service
public class OrderTypeService {

    private final OrderTypeStorePort orderTypeStore;
    private final AuditActorProvider auditActorProvider;

    public OrderTypeService(OrderTypeStorePort orderTypeStore, AuditActorProvider auditActorProvider) {
        this.orderTypeStore = orderTypeStore;
        this.auditActorProvider = auditActorProvider;
    }

    @Transactional(readOnly = true)
    public List<OrderTypeView> list(CompanyScope scope) {
        return orderTypeStore.findByCompanyIdOrderByCodeAsc(scope.companyId()).stream().map(OrderTypeView::from)
                .toList();
    }

    @Transactional
    public OrderTypeView create(CompanyScope scope, OrderTypeRequest request) {
        String code = normalize(request.code());
        if (orderTypeStore.existsByCompanyIdAndCode(scope.companyId(), code)) {
            throw duplicate(code);
        }
        OrderType type = new OrderType(scope.companyId(), code, request.name().trim(), normalize(request.numberPrefix()),
                !Boolean.FALSE.equals(request.active()), auditActorProvider.requireAppUserId());
        return OrderTypeView.from(saveOrConflict(type, code));
    }

    @Transactional
    public OrderTypeView update(CompanyScope scope, UUID id, OrderTypeRequest request) {
        OrderType type = orderTypeStore.findByIdAndCompanyId(id, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Order type not found."));
        String code = normalize(request.code());
        if (orderTypeStore.existsByCompanyIdAndCodeAndIdNot(scope.companyId(), code, id)) {
            throw duplicate(code);
        }
        type.applyChanges(code, request.name().trim(), normalize(request.numberPrefix()),
                request.active() == null ? type.active() : request.active(), auditActorProvider.requireAppUserId());
        return OrderTypeView.from(saveOrConflict(type, code));
    }

    /**
     * The active type an order names by its code, or {@code null} when it names none. An unknown or
     * inactive code is refused: numbering an order with a prefix nobody configured would hide a
     * mistake in the ERP's mapping until someone noticed the number.
     */
    @Transactional(readOnly = true)
    public OrderType resolveActive(UUID companyId, String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = normalize(code);
        OrderType type = orderTypeStore.findByCompanyIdAndCode(companyId, normalized)
                .orElseThrow(() -> new InvalidRequestException("Order type '" + normalized
                        + "' is not configured in this company (Maestros > Tipos de pedido)."));
        if (!type.active()) {
            throw new InvalidRequestException("Order type '" + normalized + "' is inactive in this company.");
        }
        return type;
    }

    @Transactional(readOnly = true)
    public Map<UUID, OrderType> byIds(UUID companyId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return orderTypeStore.findByCompanyIdAndIdIn(companyId, ids).stream()
                .collect(Collectors.toMap(OrderType::id, Function.identity()));
    }

    private OrderType saveOrConflict(OrderType type, String code) {
        try {
            return orderTypeStore.saveAndFlush(type);
        } catch (DataIntegrityViolationException raced) {
            throw duplicate(code);
        }
    }

    private static ConflictException duplicate(String code) {
        return new ConflictException("An order type with code '" + code + "' already exists in this company.");
    }

    private static String normalize(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }
}
