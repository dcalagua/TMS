package com.ebim.tms.integration.application;

import com.ebim.tms.integration.domain.IntegrationRequest;
import com.ebim.tms.integration.domain.IntegrationRequestStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One inbox row as the administration API shows it: what a partner sent, what happened, and how
 * long it took.
 *
 * <p>{@code payloadSnapshot} is deliberately absent even when the deployment retains one. The
 * history endpoint answers "did this delivery land", which needs the reference and the status,
 * not the customer names inside the body. Reading a retained payload is a database-level
 * operation for someone investigating an incident, not a routine screen.
 */
@DeclaredNullability
public record IntegrationRequestView(
        UUID id,
        UUID integrationClientId,
        String operation,
        @Nullable String idempotencyKey,
        @Nullable String externalSystem,
        @Nullable String externalReference,
        IntegrationRequestStatus status,
        int httpStatus,
        int itemCount,
        int succeededCount,
        int failedCount,
        @Nullable UUID resourceId,
        @Nullable String errorSummary,
        @Nullable String correlationId,
        OffsetDateTime receivedAt,
        OffsetDateTime completedAt,
        int durationMs) {

    public static IntegrationRequestView from(IntegrationRequest request) {
        return new IntegrationRequestView(
                request.id(),
                request.integrationClientId(),
                request.operation(),
                request.idempotencyKey(),
                request.externalSystem(),
                request.externalReference(),
                request.status(),
                request.httpStatus(),
                request.itemCount(),
                request.succeededCount(),
                request.failedCount(),
                request.resourceId(),
                request.errorSummary(),
                request.correlationId(),
                request.receivedAt(),
                request.completedAt(),
                request.durationMs());
    }
}
