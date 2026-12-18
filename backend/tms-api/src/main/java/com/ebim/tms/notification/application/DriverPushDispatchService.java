package com.ebim.tms.notification.application;

import com.ebim.tms.notification.application.DriverPushQueue.DeviceOutcome;
import com.ebim.tms.notification.application.DriverPushQueue.Prepared;
import com.ebim.tms.notification.application.port.DriverPushOutboxPort.Claimed;
import com.ebim.tms.notification.application.port.DriverPushOutboxPort.Target;
import com.ebim.tms.notification.application.port.PushNotificationPort;
import com.ebim.tms.notification.application.port.PushNotificationPort.PushResult;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import com.ebim.tms.shared.security.TenantOperationGate;
import com.ebim.tms.shared.web.CorrelationId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Drains the driver push outbox (V88, ADR-039): claim, then per company - bound to it - resolve the
 * carrier's live devices, send to each, record. The shape of {@link CustomerNotificationDispatchService}:
 *
 * <ul>
 *   <li><b>No transaction spans the call to Firebase.</b></li>
 *   <li><b>Several instances are safe</b> ({@code SKIP LOCKED} and a lease). Delivery is at least once:
 *       a node dying mid-send lets the lease lapse and the push go again.</li>
 *   <li><b>A suspended tenant rings nobody</b> (ADR-021): its rows are pushed out by
 *       {@code suspended-backoff}, untouched, and leave when it is active again. Commercial access
 *       (ADR-017) is deliberately not checked: it withdraws the commercial surface, not operation, and
 *       a driver on the road is operation.</li>
 * </ul>
 */
@Service
public class DriverPushDispatchService {

    public static final String ACTOR_LABEL = "system:driver-push";

    private static final Logger log = LoggerFactory.getLogger(DriverPushDispatchService.class);

    private static final Duration INACTIVE_BACKOFF = Duration.ofHours(6);

    private final DriverPushQueue queue;
    private final PushNotificationPort push;
    private final CompanyScopeLoader companyScopeLoader;
    private final ObjectProvider<TenantOperationGate> tenantOperationGate;
    private final PushProperties properties;

    public DriverPushDispatchService(DriverPushQueue queue, PushNotificationPort push,
            CompanyScopeLoader companyScopeLoader, ObjectProvider<TenantOperationGate> tenantOperationGate,
            PushProperties properties) {
        this.queue = queue;
        this.push = push;
        this.companyScopeLoader = companyScopeLoader;
        this.tenantOperationGate = tenantOperationGate;
        this.properties = properties;
    }

    /** One pass. @return how many pushes were handed to the provider. */
    public int dispatchDue() {
        return CorrelationId.withNewTrace(() -> {
            List<Claimed> claimed = queue.claim();
            if (claimed.isEmpty()) {
                return 0;
            }
            Map<UUID, List<UUID>> byCompany = new LinkedHashMap<>();
            claimed.forEach(row -> byCompany.computeIfAbsent(row.companyId(), key -> new ArrayList<>()).add(row.id()));
            int handed = 0;
            for (Map.Entry<UUID, List<UUID>> company : byCompany.entrySet()) {
                try {
                    handed += dispatchCompany(company.getKey(), company.getValue());
                } catch (RuntimeException failure) {
                    log.error("Driver pushes of company {} failed this pass; the lease returns them",
                            company.getKey(), failure);
                }
            }
            return handed;
        });
    }

    private int dispatchCompany(UUID companyId, List<UUID> ids) {
        Optional<CompanyScope> loaded = companyScopeLoader.loadActiveCompanyScope(companyId);
        if (loaded.isEmpty()) {
            queue.defer(ids, INACTIVE_BACKOFF);
            return 0;
        }
        CompanyScope scope = loaded.get();
        return SystemJobAuthentication.runAs(scope, ACTOR_LABEL, () -> {
            TenantOperationGate lifecycle = tenantOperationGate.getIfAvailable();
            if (lifecycle != null && lifecycle.currentSuspension(scope).isPresent()) {
                queue.defer(ids, properties.suspendedBackoff());
                return 0;
            }
            int handed = 0;
            for (UUID id : ids) {
                try {
                    Optional<Prepared> prepared = queue.prepare(scope, id);
                    if (prepared.isEmpty()) {
                        continue;
                    }
                    List<DeviceOutcome> outcomes = new ArrayList<>();
                    for (Target target : prepared.get().targets()) {
                        outcomes.add(new DeviceOutcome(target.deviceId(), send(target, prepared.get())));
                    }
                    queue.record(scope, id, push.provider(), outcomes, prepared.get().attempts());
                    handed++;
                } catch (RuntimeException failure) {
                    log.error("Driver push {} could not be processed; the lease returns it", id, failure);
                }
            }
            return handed;
        });
    }

    private PushResult send(Target target, Prepared prepared) {
        try {
            return push.send(target.registrationToken(), prepared.message());
        } catch (RuntimeException unexpected) {
            // An adapter defect is not the driver's problem to lose a push over: try again later.
            return PushResult.retryable("Unexpected " + unexpected.getClass().getSimpleName() + " from "
                    + push.provider());
        }
    }
}
