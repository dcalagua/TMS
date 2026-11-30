package com.ebim.tms.integration.connector.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * One order source of one company (V87, ADR-038): a Shopify shop, a WooCommerce shop or an Odoo
 * database, the origin its orders ship from and how its fields map onto a transport order.
 *
 * <p>Holds ciphertext and never the key: the secret is sealed and opened by
 * {@code WebhookSecretVault}, the one place in the application that holds
 * {@code tms.integration.webhooks.secret-key}. The poll bookkeeping ({@code poll_cursor},
 * {@code next_poll_at}, ...) is not mapped as writable state here: the poller moves it with
 * statements of its own so that a person editing the connector and a poll finishing never collide on
 * the optimistic version.
 */
@Entity
@Table(name = "order_connector")
public class OrderConnector {

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "connector_type", updatable = false, nullable = false)
    private OrderConnectorType type;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "external_source", updatable = false, nullable = false)
    private String externalSource;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "integration_client_id", updatable = false, nullable = false)
    private UUID integrationClientId;

    @Column(name = "origin_id", nullable = false)
    private UUID originId;

    @Column(name = "default_priority", nullable = false)
    private String defaultPriority = "NORMAL";

    @Column(name = "service_date_offset_days", nullable = false)
    private int serviceDateOffsetDays = 1;

    @Column(name = "mark_ready_for_planning", nullable = false)
    private boolean markReadyForPlanning;

    @Column(name = "default_country")
    private String defaultCountry;

    @Column(name = "geocode_destinations", nullable = false)
    private boolean geocodeDestinations;

    @Column(name = "accept_statuses", nullable = false)
    private String acceptStatuses;

    @Column(name = "cancel_statuses", nullable = false)
    private String cancelStatuses = "";

    @Column(name = "odoo_base_url")
    private String odooBaseUrl;

    @Column(name = "odoo_database")
    private String odooDatabase;

    @Column(name = "odoo_username")
    private String odooUsername;

    @Column(name = "odoo_write_back", nullable = false)
    private boolean odooWriteBack;

    @Column(name = "poll_cursor", insertable = false, updatable = false)
    private String pollCursor;

    @Column(name = "last_polled_at", insertable = false, updatable = false)
    private OffsetDateTime lastPolledAt;

    @Column(name = "last_poll_error", insertable = false, updatable = false)
    private String lastPollError;

    @Column(name = "secret_ciphertext")
    private String secretCiphertext;

    @Column(name = "secret_algorithm")
    private String secretAlgorithm;

    @Column(name = "secret_hint")
    private String secretHint;

    @Column(name = "last_event_at", insertable = false, updatable = false)
    private OffsetDateTime lastEventAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false, nullable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected OrderConnector() {
        // JPA
    }

    public OrderConnector(UUID companyId, OrderConnectorType type, String name, String externalSource,
            UUID integrationClientId, UUID originId, UUID actorId) {
        this.companyId = companyId;
        this.type = type;
        this.name = name;
        this.externalSource = externalSource;
        this.integrationClientId = integrationClientId;
        this.originId = originId;
        this.acceptStatuses = type.defaultAcceptStatuses();
        this.cancelStatuses = type.defaultCancelStatuses();
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    /** The mapping options a person edits; validated by the service before they get here. */
    public void configure(String name, UUID originId, String defaultPriority, int serviceDateOffsetDays,
            boolean markReadyForPlanning, String defaultCountry, boolean geocodeDestinations, String acceptStatuses,
            String cancelStatuses, UUID actorId) {
        this.name = name;
        this.originId = originId;
        this.defaultPriority = defaultPriority;
        this.serviceDateOffsetDays = serviceDateOffsetDays;
        this.markReadyForPlanning = markReadyForPlanning;
        this.defaultCountry = defaultCountry;
        this.geocodeDestinations = geocodeDestinations;
        this.acceptStatuses = acceptStatuses;
        this.cancelStatuses = cancelStatuses;
        this.updatedBy = actorId;
    }

    public void configureOdoo(String baseUrl, String database, String username, boolean writeBack, UUID actorId) {
        if (type != OrderConnectorType.ODOO) {
            throw new IllegalStateException("only an Odoo connector reads an Odoo server");
        }
        this.odooBaseUrl = baseUrl;
        this.odooDatabase = database;
        this.odooUsername = username;
        this.odooWriteBack = writeBack;
        this.updatedBy = actorId;
    }

    public void replaceSecret(String ciphertext, String algorithm, String hint, UUID actorId) {
        this.secretCiphertext = ciphertext;
        this.secretAlgorithm = algorithm;
        this.secretHint = hint;
        this.updatedBy = actorId;
    }

    public void setEnabled(boolean enabled, UUID actorId) {
        if (enabled && secretCiphertext == null) {
            throw new IllegalStateException("a connector without a secret cannot be enabled");
        }
        this.enabled = enabled;
        this.updatedBy = actorId;
    }

    /** {@code accept_statuses} as a set of lower-case platform values. */
    public Set<String> acceptStatusSet() {
        return split(acceptStatuses);
    }

    /** {@code cancel_statuses} as a set of lower-case platform values. */
    public Set<String> cancelStatusSet() {
        return split(cancelStatuses);
    }

    public static Set<String> split(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public UUID id() {
        return id;
    }

    public UUID companyId() {
        return companyId;
    }

    public OrderConnectorType type() {
        return type;
    }

    public String name() {
        return name;
    }

    public String externalSource() {
        return externalSource;
    }

    public boolean enabled() {
        return enabled;
    }

    public UUID integrationClientId() {
        return integrationClientId;
    }

    public UUID originId() {
        return originId;
    }

    public String defaultPriority() {
        return defaultPriority;
    }

    public int serviceDateOffsetDays() {
        return serviceDateOffsetDays;
    }

    public boolean markReadyForPlanning() {
        return markReadyForPlanning;
    }

    public String defaultCountry() {
        return defaultCountry;
    }

    public boolean geocodeDestinations() {
        return geocodeDestinations;
    }

    public String acceptStatuses() {
        return acceptStatuses;
    }

    public String cancelStatuses() {
        return cancelStatuses;
    }

    public String odooBaseUrl() {
        return odooBaseUrl;
    }

    public String odooDatabase() {
        return odooDatabase;
    }

    public String odooUsername() {
        return odooUsername;
    }

    public boolean odooWriteBack() {
        return odooWriteBack;
    }

    public String pollCursor() {
        return pollCursor;
    }

    public OffsetDateTime lastPolledAt() {
        return lastPolledAt;
    }

    public String lastPollError() {
        return lastPollError;
    }

    public String secretCiphertext() {
        return secretCiphertext;
    }

    public String secretHint() {
        return secretHint;
    }

    public boolean hasSecret() {
        return secretCiphertext != null;
    }

    public OffsetDateTime lastEventAt() {
        return lastEventAt;
    }

    public OffsetDateTime createdAt() {
        return createdAt;
    }

    public OffsetDateTime updatedAt() {
        return updatedAt;
    }

    public long version() {
        return version;
    }
}
