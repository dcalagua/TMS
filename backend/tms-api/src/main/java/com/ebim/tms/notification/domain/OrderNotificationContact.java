package com.ebim.tms.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * The consignee's phone for notices about one order, and whether they opted out (V80, ADR-032). Kept by
 * the notification module rather than on the order: the integration contract does not carry it, and
 * "may we message this person" is a notification question.
 */
@Entity
@Table(name = "order_notification_contact")
public class OrderNotificationContact {

    public static final int MAX_PHONE_LENGTH = 40;

    @Id
    @Column(name = "order_id", updatable = false, nullable = false)
    private UUID orderId;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Column(name = "phone")
    private String phone;

    /** The consignee's email for notices (V86, ADR-032 addendum), already normalised by the caller. */
    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "opted_out", nullable = false)
    private boolean optedOut;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected OrderNotificationContact() {
        // JPA
    }

    public OrderNotificationContact(UUID orderId, UUID companyId) {
        this.orderId = Objects.requireNonNull(orderId, "orderId");
        this.companyId = Objects.requireNonNull(companyId, "companyId");
    }

    public void update(String phone, boolean optedOut, UUID actorId, OffsetDateTime at) {
        update(phone, contactEmail, optedOut, actorId, at);
    }

    public void update(String phone, String contactEmail, boolean optedOut, UUID actorId, OffsetDateTime at) {
        this.phone = phone == null || phone.isBlank() ? null : phone.trim();
        this.contactEmail = contactEmail == null || contactEmail.isBlank() ? null : contactEmail.trim();
        this.optedOut = optedOut;
        this.updatedBy = actorId;
        this.updatedAt = at;
    }

    public UUID orderId() {
        return orderId;
    }

    public UUID companyId() {
        return companyId;
    }

    public String phone() {
        return phone;
    }

    public String contactEmail() {
        return contactEmail;
    }

    public boolean optedOut() {
        return optedOut;
    }

    public long version() {
        return version;
    }
}
