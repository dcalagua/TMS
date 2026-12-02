package com.ebim.tms.orders.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * One service-date change made through «Reprogramar» (migration V95, ADR-043). Append-only: the table
 * grants no UPDATE or DELETE, and every column here is {@code updatable = false}.
 */
@Entity
@Table(name = "order_reschedule")
public class OrderReschedule {

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Column(name = "order_id", updatable = false, nullable = false)
    private UUID orderId;

    @Column(name = "from_service_date", updatable = false, nullable = false)
    private LocalDate fromServiceDate;

    @Column(name = "to_service_date", updatable = false, nullable = false)
    private LocalDate toServiceDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", updatable = false, nullable = false)
    private RescheduleReason reasonCode;

    @Column(name = "note", updatable = false)
    private String note;

    @Column(name = "released_trip_id", updatable = false)
    private UUID releasedTripId;

    @Column(name = "released_shipment_number", updatable = false)
    private String releasedShipmentNumber;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false, nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_by_client", updatable = false)
    private UUID createdByClient;

    protected OrderReschedule() {
        // JPA
    }

    /** @param createdBy the person; exactly one of person and credential is set (the V31 rule) */
    public OrderReschedule(UUID companyId, UUID orderId, LocalDate fromServiceDate, LocalDate toServiceDate,
            RescheduleReason reasonCode, String note, UUID releasedTripId, String releasedShipmentNumber,
            UUID createdBy, UUID createdByClient) {
        if ((createdBy == null) == (createdByClient == null)) {
            throw new IllegalArgumentException("a reschedule names exactly one actor");
        }
        this.companyId = companyId;
        this.orderId = orderId;
        this.fromServiceDate = fromServiceDate;
        this.toServiceDate = toServiceDate;
        this.reasonCode = reasonCode;
        this.note = note;
        this.releasedTripId = releasedTripId;
        this.releasedShipmentNumber = releasedShipmentNumber;
        this.createdBy = createdBy;
        this.createdByClient = createdByClient;
    }

    public UUID id() {
        return id;
    }

    public UUID companyId() {
        return companyId;
    }

    public UUID orderId() {
        return orderId;
    }

    public LocalDate fromServiceDate() {
        return fromServiceDate;
    }

    public LocalDate toServiceDate() {
        return toServiceDate;
    }

    public RescheduleReason reasonCode() {
        return reasonCode;
    }

    public String note() {
        return note;
    }

    public UUID releasedTripId() {
        return releasedTripId;
    }

    public String releasedShipmentNumber() {
        return releasedShipmentNumber;
    }

    public OffsetDateTime createdAt() {
        return createdAt;
    }

    public UUID createdBy() {
        return createdBy;
    }

    public UUID createdByClient() {
        return createdByClient;
    }
}
