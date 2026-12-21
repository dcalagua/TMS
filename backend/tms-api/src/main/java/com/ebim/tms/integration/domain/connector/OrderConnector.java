package com.ebim.tms.integration.domain.connector;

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
 * One order source of one company (V87/V92, ADR-038): a Shopify, WooCommerce, Jumpseller or Tiendanube
 * shop, an Odoo database or a SAP Business One company, the origin its orders ship from and how its fields
 * map onto a transport order.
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

    /** Tiendanube (V92): the store a webhook must name, and the sealed REST access token. */
    @Column(name = "tiendanube_store_id")
    private String tiendanubeStoreId;

    @Column(name = "api_token_ciphertext")
    private String apiTokenCiphertext;

    @Column(name = "api_token_algorithm")
    private String apiTokenAlgorithm;

    @Column(name = "api_token_hint")
    private String apiTokenHint;

    /** SAP Business One Service Layer (V92). */
    @Column(name = "sapb1_base_url")
    private String sapb1BaseUrl;

    @Column(name = "sapb1_company_db")
    private String sapb1CompanyDb;

    @Column(name = "sapb1_username")
    private String sapb1Username;

    @Enumerated(EnumType.STRING)
    @Column(name = "sapb1_document")
    private SapB1Document sapb1Document;

    @Column(name = "sapb1_write_back", nullable = false)
    private boolean sapb1WriteBack;

    @Column(name = "sapb1_write_back_field")
    private String sapb1WriteBackField;

    @Column(name = "sapb1_tls_sha256")
    private String sapb1TlsSha256;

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

    /** Tiendanube (V92): the store whose webhooks this connector accepts and whose orders it reads. */
    public void configureTiendanube(String storeId, UUID actorId) {
        if (type != OrderConnectorType.TIENDANUBE) {
            throw new IllegalStateException("only a Tiendanube connector names a Tiendanube store");
        }
        this.tiendanubeStoreId = storeId;
        this.updatedBy = actorId;
    }

    /** SAP Business One (V92): the Service Layer, the documents read and the optional write-back and pin. */
    public void configureSapB1(String baseUrl, String companyDb, String username, SapB1Document document,
            boolean writeBack,
            String writeBackField, String tlsSha256, UUID actorId) {
        if (type != OrderConnectorType.SAP_B1) {
            throw new IllegalStateException("only a SAP Business One connector reads a Service Layer");
        }
        this.sapb1BaseUrl = baseUrl;
        this.sapb1CompanyDb = companyDb;
        this.sapb1Username = username;
        this.sapb1Document = document;
        this.sapb1WriteBack = writeBack;
        this.sapb1WriteBackField = writeBackField;
        this.sapb1TlsSha256 = tlsSha256;
        this.updatedBy = actorId;
    }

    public void replaceSecret(String ciphertext, String algorithm, String hint, UUID actorId) {
        this.secretCiphertext = ciphertext;
        this.secretAlgorithm = algorithm;
        this.secretHint = hint;
        this.updatedBy = actorId;
    }

    /** Tiendanube's REST access token (V92), sealed like the secret. */
    public void replaceApiToken(String ciphertext, String algorithm, String hint, UUID actorId) {
        if (type != OrderConnectorType.TIENDANUBE) {
            throw new IllegalStateException("only a Tiendanube connector holds an API access token");
        }
        this.apiTokenCiphertext = ciphertext;
        this.apiTokenAlgorithm = algorithm;
        this.apiTokenHint = hint;
        this.updatedBy = actorId;
    }

    /** Whether everything the connector needs to act is stored: its secret and, for Tiendanube, the token. */
    public boolean hasCredentials() {
        return secretCiphertext != null && (type != OrderConnectorType.TIENDANUBE || apiTokenCiphertext != null);
    }

    public void setEnabled(boolean enabled, UUID actorId) {
        if (enabled && !hasCredentials()) {
            throw new IllegalStateException("a connector without its secret cannot be enabled");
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

    public String tiendanubeStoreId() {
        return tiendanubeStoreId;
    }

    public String apiTokenCiphertext() {
        return apiTokenCiphertext;
    }

    public String apiTokenHint() {
        return apiTokenHint;
    }

    public boolean hasApiToken() {
        return apiTokenCiphertext != null;
    }

    public String sapb1BaseUrl() {
        return sapb1BaseUrl;
    }

    public String sapb1CompanyDb() {
        return sapb1CompanyDb;
    }

    public String sapb1Username() {
        return sapb1Username;
    }

    public SapB1Document sapb1Document() {
        return sapb1Document;
    }

    public boolean sapb1WriteBack() {
        return sapb1WriteBack;
    }

    public String sapb1WriteBackField() {
        return sapb1WriteBackField;
    }

    public String sapb1TlsSha256() {
        return sapb1TlsSha256;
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
