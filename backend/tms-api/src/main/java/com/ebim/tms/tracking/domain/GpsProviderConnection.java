package com.ebim.tms.tracking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * One telematics vendor account of one company (V85, ADR-007 addendum).
 *
 * <p>Holds ciphertext and a four-character hint, never a usable secret - the cipher lives behind
 * {@code CredentialSealPort}, held by the services - so nothing here can accidentally render, log or
 * compare a credential, the rule {@code WebhookSubscription} keeps for the same reason.
 *
 * <p>The poll bookkeeping ({@code nextPollAt}, the lease, the circuit) is written by the poller's own
 * statements ({@code GpsPollClaims}); the administrator's edits never touch it except to reset the
 * circuit when the credential changes or the connection is switched back on - a new credential
 * deserves a fresh try. {@link DynamicUpdate} keeps an edit from writing back the bookkeeping it
 * happened to load.
 */
@Entity
@DynamicUpdate
@Table(name = "gps_provider_connection")
public class GpsProviderConnection {

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", updatable = false, nullable = false)
    private GpsProvider provider;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "source_slug", nullable = false)
    private String sourceSlug;

    @Column(name = "endpoint_url")
    private String endpointUrl;

    @Column(name = "account_label")
    private String accountLabel;

    @Column(name = "credential_ciphertext")
    private String credentialCiphertext;

    @Column(name = "credential_hint")
    private String credentialHint;

    @Column(name = "credential_updated_at")
    private OffsetDateTime credentialUpdatedAt;

    @ColumnTransformer(read = "field_mapping::text", write = "?::jsonb")
    @Column(name = "field_mapping")
    private String fieldMapping;

    @Column(name = "poll_interval_seconds", nullable = false)
    private int pollIntervalSeconds;

    @Column(name = "next_poll_at")
    private OffsetDateTime nextPollAt;

    @Column(name = "poll_cursor")
    private OffsetDateTime pollCursor;

    @Column(name = "last_poll_at")
    private OffsetDateTime lastPollAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_poll_status")
    private GpsPollStatus lastPollStatus;

    @Column(name = "last_poll_error")
    private String lastPollError;

    @Column(name = "last_poll_positions")
    private Integer lastPollPositions;

    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures;

    @Column(name = "circuit_open_until")
    private OffsetDateTime circuitOpenUntil;

    @Column(name = "last_received_at")
    private OffsetDateTime lastReceivedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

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

    protected GpsProviderConnection() {
        // JPA
    }

    public GpsProviderConnection(UUID companyId, GpsProvider provider, String displayName, String sourceSlug,
            String endpointUrl, String accountLabel, String fieldMapping, int pollIntervalSeconds, UUID actorId) {
        this.companyId = companyId;
        this.provider = provider;
        this.displayName = displayName;
        this.enabled = true;
        this.sourceSlug = sourceSlug;
        this.endpointUrl = endpointUrl;
        this.accountLabel = accountLabel;
        this.fieldMapping = fieldMapping;
        this.pollIntervalSeconds = pollIntervalSeconds;
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    public void edit(String displayName, String sourceSlug, String endpointUrl, String accountLabel,
            String fieldMapping, int pollIntervalSeconds, boolean enabled, UUID actorId) {
        this.displayName = displayName;
        this.sourceSlug = sourceSlug;
        this.endpointUrl = endpointUrl;
        this.accountLabel = accountLabel;
        this.fieldMapping = fieldMapping;
        this.pollIntervalSeconds = pollIntervalSeconds;
        if (enabled && !this.enabled) {
            closeCircuit();
        }
        this.enabled = enabled;
        this.updatedBy = actorId;
    }

    /** A new credential: sealed by the caller, and the circuit is closed so it is tried at once. */
    public void replaceCredential(String ciphertext, String hint, OffsetDateTime at, UUID actorId) {
        this.credentialCiphertext = ciphertext;
        this.credentialHint = hint;
        this.credentialUpdatedAt = at;
        this.updatedBy = actorId;
        closeCircuit();
    }

    private void closeCircuit() {
        this.consecutiveFailures = 0;
        this.circuitOpenUntil = null;
        this.nextPollAt = null;
    }

    public void markReceived(OffsetDateTime at) {
        this.lastReceivedAt = at;
    }

    public UUID id() {
        return id;
    }

    public UUID companyId() {
        return companyId;
    }

    public GpsProvider provider() {
        return provider;
    }

    public String displayName() {
        return displayName;
    }

    public boolean enabled() {
        return enabled;
    }

    public String sourceSlug() {
        return sourceSlug;
    }

    public String endpointUrl() {
        return endpointUrl;
    }

    public String accountLabel() {
        return accountLabel;
    }

    public String credentialCiphertext() {
        return credentialCiphertext;
    }

    public boolean hasCredential() {
        return credentialCiphertext != null;
    }

    public String credentialHint() {
        return credentialHint;
    }

    public OffsetDateTime credentialUpdatedAt() {
        return credentialUpdatedAt;
    }

    public String fieldMapping() {
        return fieldMapping;
    }

    public int pollIntervalSeconds() {
        return pollIntervalSeconds;
    }

    public OffsetDateTime nextPollAt() {
        return nextPollAt;
    }

    public OffsetDateTime pollCursor() {
        return pollCursor;
    }

    public OffsetDateTime lastPollAt() {
        return lastPollAt;
    }

    public GpsPollStatus lastPollStatus() {
        return lastPollStatus;
    }

    public String lastPollError() {
        return lastPollError;
    }

    public Integer lastPollPositions() {
        return lastPollPositions;
    }

    public int consecutiveFailures() {
        return consecutiveFailures;
    }

    public OffsetDateTime circuitOpenUntil() {
        return circuitOpenUntil;
    }

    public OffsetDateTime lastReceivedAt() {
        return lastReceivedAt;
    }

    public long version() {
        return version;
    }

    public OffsetDateTime createdAt() {
        return createdAt;
    }

    public OffsetDateTime updatedAt() {
        return updatedAt;
    }
}
