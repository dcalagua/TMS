package com.ebim.tms.integration.connector.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Where an order came from, for the order detail: the connector and the platform's own id and number.
 * Readable by anyone who can read the order - it names a shop, not its configuration.
 */
public record OrderSourceView(
        UUID connectorId,
        String connectorName,
        String connectorType,
        String externalId,
        String externalNumber,
        String lastStatus,
        OffsetDateTime lastReceivedAt) {
}
