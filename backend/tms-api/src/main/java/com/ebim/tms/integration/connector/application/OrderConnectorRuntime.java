package com.ebim.tms.integration.connector.application;

import com.ebim.tms.integration.application.IntegrationPrincipal;
import com.ebim.tms.integration.connector.domain.OrderConnector;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorRepository;
import com.ebim.tms.integration.domain.IntegrationClient;
import com.ebim.tms.integration.infrastructure.IntegrationClientRepository;
import com.ebim.tms.integration.security.IntegrationAuthenticationToken;
import com.ebim.tms.shared.security.CommercialAccessGate;
import com.ebim.tms.shared.security.CommercialAccessSuspendedException;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import com.ebim.tms.shared.security.TenantOperationGate;
import com.ebim.tms.shared.security.TenantSuspendedException;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Puts a connector to work as what it is: its own integration credential, in its own company.
 *
 * <p>A webhook from a shop and a poll of Odoo both start with no security context - the first is an
 * anonymous HTTP request on its own chain, the second a scheduler thread. Before any business statement
 * runs, this class installs the connector's {@link IntegrationPrincipal} the way
 * {@code IntegrationAuthenticationFilter} installs a partner's, so that:
 *
 * <ul>
 *   <li>{@code TenantScopedDataSource} switches to {@code tms_app} bound to the connector's company and
 *       RLS (ADR-005) filters every statement - including the order and location intake;</li>
 *   <li>the audit trail names {@code integration-client:<clientId>}, the credential the connector was
 *       created with, and a hold names it in {@code created_by_client};</li>
 *   <li>a credential an administrator deactivated or revoked stops the connector: {@link #bind} finds no
 *       principal and the delivery is refused.</li>
 * </ul>
 *
 * <p>It also answers the two tenant gates the partner chain applies in filters (ADR-017, ADR-021), since
 * neither chain filter sees a connector's work.
 */
@Component
public class OrderConnectorRuntime {

    static final String LABEL_PREFIX = "order-connector:";

    private final CompanyScopeLoader companyScopeLoader;
    private final OrderConnectorRepository connectors;
    private final IntegrationClientRepository clients;
    private final ObjectProvider<TenantOperationGate> tenantOperationGate;
    private final ObjectProvider<CommercialAccessGate> commercialAccessGate;
    private final TransactionTemplate readOnly;

    public OrderConnectorRuntime(CompanyScopeLoader companyScopeLoader, OrderConnectorRepository connectors,
            IntegrationClientRepository clients, ObjectProvider<TenantOperationGate> tenantOperationGate,
            ObjectProvider<CommercialAccessGate> commercialAccessGate, PlatformTransactionManager transactionManager) {
        this.companyScopeLoader = companyScopeLoader;
        this.connectors = connectors;
        this.clients = clients;
        this.tenantOperationGate = tenantOperationGate;
        this.commercialAccessGate = commercialAccessGate;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    /** A connector with the credential it acts as. */
    public record Bound(OrderConnector connector, IntegrationPrincipal principal) {

        public CompanyScope scope() {
            return principal.companyScope();
        }
    }

    /**
     * The connector and its principal, read under RLS bound to {@code companyId}; empty when the company
     * or its organization is inactive, the connector does not exist there, or its credential is
     * deactivated or revoked.
     */
    public Optional<Bound> bind(UUID connectorId, UUID companyId) {
        Optional<CompanyScope> scope = companyScopeLoader.loadActiveCompanyScope(companyId);
        if (scope.isEmpty()) {
            return Optional.empty();
        }
        return SystemJobAuthentication.runAs(scope.get(), LABEL_PREFIX + connectorId, () -> readOnly.execute(status -> {
            Optional<OrderConnector> connector = connectors.findByIdAndCompanyId(connectorId, companyId);
            if (connector.isEmpty()) {
                return Optional.<Bound>empty();
            }
            Optional<IntegrationClient> client = clients.findByIdAndCompanyId(connector.get().integrationClientId(),
                    companyId);
            if (client.isEmpty() || client.get().isRevoked() || !client.get().active()) {
                return Optional.<Bound>empty();
            }
            IntegrationClient credential = client.get();
            return Optional.of(new Bound(connector.get(), new IntegrationPrincipal(credential.id(),
                    credential.clientId(), credential.name(), scope.get(), credential.carrierId(),
                    credential.scopeValues())));
        }));
    }

    /** Runs {@code work} as the connector's credential and restores the previous context, always. */
    public <T> T runAs(Bound bound, Supplier<T> work) {
        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new IntegrationAuthenticationToken(bound.principal()));
        SecurityContextHolder.setContext(context);
        try {
            return work.get();
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    /**
     * ADR-021 and ADR-017 for a connector: a suspended organization or a withdrawn commercial access
     * writes nothing, whoever writes. Asked on the company's own connection, like the filters do.
     *
     * @throws TenantSuspendedException 423, the same answer the partner chain gives
     * @throws CommercialAccessSuspendedException the same answer the commercial filter gives
     */
    public void requireOperational(CompanyScope scope) {
        SystemJobAuthentication.runAs(scope, LABEL_PREFIX + "gate", () -> {
            TenantOperationGate lifecycle = tenantOperationGate.getIfAvailable();
            if (lifecycle != null) {
                Optional<TenantOperationGate.Suspension> suspension = lifecycle.currentSuspension(scope);
                if (suspension.isPresent()) {
                    throw new TenantSuspendedException(suspension.get().reason(),
                            "This organization's TMS operation is suspended. Data remains available for reading.");
                }
            }
            CommercialAccessGate commercial = commercialAccessGate.getIfAvailable();
            if (commercial != null && !commercial.check(scope).allowed()) {
                throw new CommercialAccessSuspendedException(
                        "This organization's TMS subscription is not active. Contact your EBIM account manager.");
            }
            return null;
        });
    }
}
