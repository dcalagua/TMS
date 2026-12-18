package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.CodCollectionStorePort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What was covered for an order or a collection task on EVERY trip, as the office sees it (V98, ADR-046,
 * defects E12/E13).
 *
 * <p>A carrier or driver session sees only the collections of its own trips (V93/V96 policies). The
 * over-collection ceiling and the balance the driver is shown must count every payment, including those a
 * different carrier - or another driver of the same carrier - took on an earlier attempt; otherwise the
 * same order could be collected twice. So the part on OTHER trips is read from the office's view: in a
 * read-only transaction of its own, as a machine context with the company and no carrier, no driver and no
 * permission ({@link CompanyScope#withoutCarrier}) - the technique ADR-044 uses for the dispatch readiness
 * of a driver's start. Nothing is written there and nothing it reads is returned beyond one sum per subject.
 *
 * <p>The part on THE caller's trip is read in the caller's own transaction, which sees its trip and its
 * own uncommitted rows: a response composed after a collection already counts it.
 *
 * <p>Ordering against concurrency is the caller's: lock the order's terms (or the task) first, then ask.
 * A competing payment waits on that lock until it commits, and the fresh transaction opened here after the
 * lock sees it.
 */
@Component
public class CodOwnerLedger {

    /** The label the owner-level read runs under (a machine context with no permission). */
    static final String LABEL = "cod-owner-ledger";

    private final CodCollectionStorePort store;
    private final TransactionTemplate officeRead;

    public CodOwnerLedger(CodCollectionStorePort store, ObjectProvider<PlatformTransactionManager> transactionManager) {
        this.store = store;
        PlatformTransactionManager manager = transactionManager.getIfAvailable();
        if (manager == null) {
            this.officeRead = null;
        } else {
            this.officeRead = new TransactionTemplate(manager);
            this.officeRead.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.officeRead.setReadOnly(true);
        }
    }



    /**
     * The net covered per order on every trip - money, credit and corrections. {@code tripId} is the trip
     * the caller works on (its part is read in the caller's session); null reads everything as the office.
     */
    public Map<UUID, BigDecimal> coveredByOrders(CompanyScope scope, Collection<UUID> orderIds, UUID tripId) {
        if (!scope.isCarrierScoped() || officeRead == null) {
            return store.coveredByOrders(scope.companyId(), orderIds, null);
        }
        Map<UUID, BigDecimal> elsewhere = asOffice(scope,
                () -> store.coveredByOrders(scope.companyId(), orderIds, tripId));
        return tripId == null ? elsewhere : merge(elsewhere, here(scope, orderIds, tripId, false));
    }

    /** {@link #coveredByOrders} for collection tasks. */
    public Map<UUID, BigDecimal> coveredByTasks(CompanyScope scope, Collection<UUID> taskIds, UUID tripId) {
        if (!scope.isCarrierScoped() || officeRead == null) {
            return store.coveredByTasks(scope.companyId(), taskIds, null);
        }
        Map<UUID, BigDecimal> elsewhere = asOffice(scope,
                () -> store.coveredByTasks(scope.companyId(), taskIds, tripId));
        return tripId == null ? elsewhere : merge(elsewhere, here(scope, taskIds, tripId, true));
    }

    public BigDecimal coveredForOrder(CompanyScope scope, UUID orderId, UUID tripId) {
        return coveredByOrders(scope, java.util.Set.of(orderId), tripId).getOrDefault(orderId, BigDecimal.ZERO);
    }

    public BigDecimal coveredForTask(CompanyScope scope, UUID taskId, UUID tripId) {
        return coveredByTasks(scope, java.util.Set.of(taskId), tripId).getOrDefault(taskId, BigDecimal.ZERO);
    }

    /** The caller's own trip, in the caller's transaction (its trip is visible to it). */
    private Map<UUID, BigDecimal> here(CompanyScope scope, Collection<UUID> ids, UUID tripId, boolean tasks) {
        Map<UUID, BigDecimal> sums = new HashMap<>();
        store.forTrip(scope.companyId(), tripId).forEach(row -> {
            UUID subject = tasks ? row.collectionTaskId() : row.orderId();
            if (subject != null && ids.contains(subject)) {
                sums.merge(subject, row.amount(), BigDecimal::add);
            }
        });
        return sums;
    }

    private <T> T asOffice(CompanyScope scope, Supplier<T> read) {
        CompanyScope office = scope.withoutCarrier();
        return SystemJobAuthentication.runAs(office, LABEL, () -> officeRead.execute(status -> read.get()));
    }

    private static Map<UUID, BigDecimal> merge(Map<UUID, BigDecimal> left, Map<UUID, BigDecimal> right) {
        Map<UUID, BigDecimal> merged = new HashMap<>(left);
        right.forEach((id, amount) -> merged.merge(id, amount, BigDecimal::add));
        return merged;
    }
}
