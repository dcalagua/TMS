package com.ebim.tms.integration.connector.application;

import com.ebim.tms.integration.connector.domain.OrderConnector;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * An order connector as the settings screen shows it. Never the secret: {@code keyConfigured} says one
 * is stored and {@code secretHint} which one (its last four characters).
 *
 * @param webhookPath the path the shop must call ({@code /integration/v1/connectors/{id}/shopify}); null
 *                    for Odoo, which is pulled
 * @param webhookUrl  the full URL when the deployment set {@code tms.connectors.public-api-base-url};
 *                    otherwise null and the screen builds it from the API address it already uses
 */
public record OrderConnectorView(
        UUID id,
        String type,
        String name,
        String externalSource,
        boolean enabled,
        UUID integrationClientId,
        UUID originId,
        String originCode,
        String defaultPriority,
        int serviceDateOffsetDays,
        boolean markReadyForPlanning,
        String defaultCountry,
        boolean geocodeDestinations,
        String acceptStatuses,
        String cancelStatuses,
        String odooBaseUrl,
        String odooDatabase,
        String odooUsername,
        boolean odooWriteBack,
        boolean keyConfigured,
        String secretHint,
        String webhookPath,
        String webhookUrl,
        String pollCursor,
        OffsetDateTime lastPolledAt,
        String lastPollError,
        OffsetDateTime lastEventAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        long version) {

    static OrderConnectorView of(OrderConnector connector, String originCode, String publicApiBaseUrl) {
        String path = connector.type().isWebhook()
                ? "/integration/v1/connectors/" + connector.id() + "/" + connector.type().webhookSegment()
                : null;
        String url = path == null || publicApiBaseUrl == null || publicApiBaseUrl.isBlank() ? null
                : publicApiBaseUrl.replaceAll("/+$", "") + path;
        return new OrderConnectorView(connector.id(), connector.type().name(), connector.name(),
                connector.externalSource(), connector.enabled(), connector.integrationClientId(),
                connector.originId(), originCode, connector.defaultPriority(), connector.serviceDateOffsetDays(),
                connector.markReadyForPlanning(), connector.defaultCountry(), connector.geocodeDestinations(),
                connector.acceptStatuses(), connector.cancelStatuses(), connector.odooBaseUrl(),
                connector.odooDatabase(), connector.odooUsername(), connector.odooWriteBack(), connector.hasSecret(),
                connector.secretHint(), path, url, connector.pollCursor(), connector.lastPolledAt(),
                connector.lastPollError(), connector.lastEventAt(), connector.createdAt(), connector.updatedAt(),
                connector.version());
    }
}
