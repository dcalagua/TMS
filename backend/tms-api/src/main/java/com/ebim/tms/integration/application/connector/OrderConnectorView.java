package com.ebim.tms.integration.application.connector;

import com.ebim.tms.integration.domain.connector.OrderConnector;
import com.ebim.tms.integration.domain.connector.OrderConnectorType;
import com.ebim.tms.integration.domain.connector.SapB1Document;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An order connector as the settings screen shows it. Never the secret nor the Tiendanube access token:
 * {@code keyConfigured} / {@code apiTokenConfigured} say one is stored and {@code secretHint} /
 * {@code apiTokenHint} which one (its last four characters).
 *
 * @param webhookPath the path the shop must call ({@code /integration/v1/connectors/{id}/shopify}); null
 *                    for Odoo and SAP Business One, which are pulled
 * @param webhookUrl  the full URL when the deployment set {@code tms.connectors.public-api-base-url};
 *                    otherwise null and the screen builds it from the API address it already uses
 */
@DeclaredNullability
public record OrderConnectorView(
        UUID id,
        OrderConnectorType type,
        String name,
        String externalSource,
        boolean enabled,
        UUID integrationClientId,
        UUID originId,
        @Nullable String originCode,
        String defaultPriority,
        int serviceDateOffsetDays,
        boolean markReadyForPlanning,
        @Nullable String defaultCountry,
        boolean geocodeDestinations,
        String acceptStatuses,
        String cancelStatuses,
        @Nullable String odooBaseUrl,
        @Nullable String odooDatabase,
        @Nullable String odooUsername,
        boolean odooWriteBack,
        boolean keyConfigured,
        @Nullable String secretHint,
        @Nullable String webhookPath,
        @Nullable String webhookUrl,
        @Nullable String pollCursor,
        @Nullable OffsetDateTime lastPolledAt,
        @Nullable String lastPollError,
        @Nullable OffsetDateTime lastEventAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        long version,
        @Nullable String storeId,
        boolean apiTokenConfigured,
        @Nullable String apiTokenHint,
        @Nullable String sapb1BaseUrl,
        @Nullable String sapb1CompanyDb,
        @Nullable String sapb1Username,
        @Nullable SapB1Document sapb1Document,
        boolean sapb1WriteBack,
        @Nullable String sapb1WriteBackField,
        @Nullable String sapb1TlsSha256) {

    static OrderConnectorView of(OrderConnector connector, String originCode, String publicApiBaseUrl) {
        String path = connector.type().isWebhook()
                ? "/integration/v1/connectors/" + connector.id() + "/" + connector.type().webhookSegment()
                : null;
        String url = path == null || publicApiBaseUrl == null || publicApiBaseUrl.isBlank() ? null
                : publicApiBaseUrl.replaceAll("/+$", "") + path;
        return new OrderConnectorView(connector.id(), connector.type(), connector.name(),
                connector.externalSource(), connector.enabled(), connector.integrationClientId(),
                connector.originId(), originCode, connector.defaultPriority(), connector.serviceDateOffsetDays(),
                connector.markReadyForPlanning(), connector.defaultCountry(), connector.geocodeDestinations(),
                connector.acceptStatuses(), connector.cancelStatuses(), connector.odooBaseUrl(),
                connector.odooDatabase(), connector.odooUsername(), connector.odooWriteBack(), connector.hasSecret(),
                connector.secretHint(), path, url, connector.pollCursor(), connector.lastPolledAt(),
                connector.lastPollError(), connector.lastEventAt(), connector.createdAt(), connector.updatedAt(),
                connector.version(), connector.tiendanubeStoreId(), connector.hasApiToken(), connector.apiTokenHint(),
                connector.sapb1BaseUrl(), connector.sapb1CompanyDb(), connector.sapb1Username(),
                connector.sapb1Document(), connector.sapb1WriteBack(), connector.sapb1WriteBackField(),
                connector.sapb1TlsSha256());
    }
}
