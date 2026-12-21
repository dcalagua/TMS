package com.ebim.tms.integration.application.connector;

import com.ebim.tms.integration.domain.connector.ConnectorEventStatus;
import com.ebim.tms.integration.domain.connector.OrderConnectorEvent;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One line of a connector's event log. The payload is not part of it: it carries a shop's customer
 * data and exists only to be re-read by a retry.
 *
 * @param retryable a {@code FAILED} event whose payload is still stored
 */
@DeclaredNullability
public record OrderConnectorEventView(
        UUID id,
        UUID connectorId,
        String topic,
        String externalId,
        @Nullable String externalNumber,
        ConnectorEventStatus status,
        @Nullable String detail,
        @Nullable UUID orderId,
        @Nullable String orderNumber,
        int attempts,
        @Nullable OffsetDateTime sourceUpdatedAt,
        OffsetDateTime receivedAt,
        @Nullable OffsetDateTime processedAt,
        @Nullable OffsetDateTime writtenBackAt,
        boolean retryable) {

    static OrderConnectorEventView of(OrderConnectorEvent event) {
        return new OrderConnectorEventView(event.id(), event.connectorId(), event.topic(), event.externalId(),
                event.externalNumber(), event.status(), event.detail(), event.orderId(), event.orderNumber(),
                event.attempts(), event.sourceUpdatedAt(), event.receivedAt(), event.processedAt(),
                event.writtenBackAt(), event.status() == ConnectorEventStatus.FAILED && event.payload() != null);
    }
}
