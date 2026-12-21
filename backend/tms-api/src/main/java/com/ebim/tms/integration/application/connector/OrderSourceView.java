package com.ebim.tms.integration.application.connector;

import com.ebim.tms.integration.domain.connector.ConnectorEventStatus;
import com.ebim.tms.integration.domain.connector.OrderConnectorType;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Where an order came from, for the order detail: the connector and the platform's own id and number.
 * Readable by anyone who can read the order - it names a shop, not its configuration.
 */
@DeclaredNullability
public record OrderSourceView(
        UUID connectorId,
        String connectorName,
        OrderConnectorType connectorType,
        String externalId,
        @Nullable String externalNumber,
        ConnectorEventStatus lastStatus,
        OffsetDateTime lastReceivedAt) {
}
