package com.ebim.tms.integration.connector.application;

import com.ebim.tms.integration.connector.domain.ConnectorEventStatus;
import com.ebim.tms.integration.connector.domain.OrderConnectorEvent;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One line of a connector's event log. The payload is not part of it: it carries a shop's customer
 * data and exists only to be re-read by a retry.
 *
 * @param retryable a {@code FAILED} event whose payload is still stored
 */
public record OrderConnectorEventView(
        UUID id,
        UUID connectorId,
        String topic,
        String externalId,
        String externalNumber,
        String status,
        String detail,
        UUID orderId,
        String orderNumber,
        int attempts,
        OffsetDateTime sourceUpdatedAt,
        OffsetDateTime receivedAt,
        OffsetDateTime processedAt,
        OffsetDateTime writtenBackAt,
        boolean retryable) {

    static OrderConnectorEventView of(OrderConnectorEvent event) {
        return new OrderConnectorEventView(event.id(), event.connectorId(), event.topic(), event.externalId(),
                event.externalNumber(), event.status().name(), event.detail(), event.orderId(), event.orderNumber(),
                event.attempts(), event.sourceUpdatedAt(), event.receivedAt(), event.processedAt(),
                event.writtenBackAt(), event.status() == ConnectorEventStatus.FAILED && event.payload() != null);
    }
}
