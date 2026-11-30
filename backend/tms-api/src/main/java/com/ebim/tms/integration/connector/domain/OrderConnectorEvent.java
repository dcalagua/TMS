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
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * One webhook delivery or one pulled record of an order connector, and what TMS did with it (V88).
 *
 * <p>The payload is kept while the event is {@code RECEIVED} or {@code FAILED} - it is what a retry
 * re-reads - and dropped the moment the event reaches any other status
 * ({@code ck_order_connector_event_payload}), so a shop's customer addresses do not pile up in a log.
 */
@Entity
@Table(name = "order_connector_event")
public class OrderConnectorEvent {

    /** The longest {@code detail} the table accepts. */
    public static final int MAX_DETAIL = 1000;

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Column(name = "connector_id", updatable = false, nullable = false)
    private UUID connectorId;

    @Column(name = "topic", updatable = false, nullable = false)
    private String topic;

    @Column(name = "external_id", updatable = false, nullable = false)
    private String externalId;

    @Column(name = "external_number")
    private String externalNumber;

    @Column(name = "payload_hash", updatable = false, nullable = false)
    private String payloadHash;

    @Column(name = "payload")
    private String payload;

    @Column(name = "source_updated_at")
    private OffsetDateTime sourceUpdatedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ConnectorEventStatus status = ConnectorEventStatus.RECEIVED;

    @Column(name = "detail")
    private String detail;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "order_number")
    private String orderNumber;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "received_at", updatable = false, nullable = false)
    private OffsetDateTime receivedAt;

    @Column(name = "processed_at")
    private OffsetDateTime processedAt;

    @Column(name = "written_back_at")
    private OffsetDateTime writtenBackAt;

    @Column(name = "delivered_written_back_at")
    private OffsetDateTime deliveredWrittenBackAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected OrderConnectorEvent() {
        // JPA
    }

    public OrderConnectorEvent(UUID companyId, UUID connectorId, String topic, String externalId, String externalNumber,
            String payloadHash, String payload, OffsetDateTime sourceUpdatedAt, OffsetDateTime receivedAt) {
        this.companyId = companyId;
        this.connectorId = connectorId;
        this.topic = topic;
        this.externalId = externalId;
        this.externalNumber = externalNumber;
        this.payloadHash = payloadHash;
        this.payload = payload;
        this.sourceUpdatedAt = sourceUpdatedAt;
        this.receivedAt = receivedAt;
    }

    /** Records the outcome of one processing attempt; drops the payload unless a retry may need it. */
    public void finish(ConnectorEventStatus outcome, String detail, UUID orderId, String orderNumber,
            OffsetDateTime at) {
        this.status = outcome;
        this.detail = truncate(detail);
        if (orderId != null) {
            this.orderId = orderId;
            this.orderNumber = orderNumber;
        }
        this.attempts++;
        this.processedAt = at;
        if (!outcome.keepsPayload()) {
            this.payload = null;
        }
    }

    public void markWrittenBack(OffsetDateTime at) {
        this.writtenBackAt = at;
    }

    public void markDeliveredWrittenBack(OffsetDateTime at) {
        this.deliveredWrittenBackAt = at;
    }

    private static String truncate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() <= MAX_DETAIL ? trimmed : trimmed.substring(0, MAX_DETAIL - 1) + "…";
    }

    public UUID id() {
        return id;
    }

    public UUID companyId() {
        return companyId;
    }

    public UUID connectorId() {
        return connectorId;
    }

    public String topic() {
        return topic;
    }

    public String externalId() {
        return externalId;
    }

    public String externalNumber() {
        return externalNumber;
    }

    public String payloadHash() {
        return payloadHash;
    }

    public String payload() {
        return payload;
    }

    public OffsetDateTime sourceUpdatedAt() {
        return sourceUpdatedAt;
    }

    public ConnectorEventStatus status() {
        return status;
    }

    public String detail() {
        return detail;
    }

    public UUID orderId() {
        return orderId;
    }

    public String orderNumber() {
        return orderNumber;
    }

    public int attempts() {
        return attempts;
    }

    public OffsetDateTime receivedAt() {
        return receivedAt;
    }

    public OffsetDateTime processedAt() {
        return processedAt;
    }

    public OffsetDateTime writtenBackAt() {
        return writtenBackAt;
    }

    public OffsetDateTime deliveredWrittenBackAt() {
        return deliveredWrittenBackAt;
    }

    public long version() {
        return version;
    }
}
