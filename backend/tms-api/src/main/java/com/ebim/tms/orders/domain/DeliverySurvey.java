package com.ebim.tms.orders.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * The customer's rating of a delivery (migration V80, ADR-029 addendum), written anonymously through a
 * tracking link. One per order, immutable: {@code tms_app} may insert and read it, never change it.
 */
@Entity
@Table(name = "delivery_survey")
public class DeliverySurvey {

    public static final int MIN_RATING = 1;
    public static final int MAX_RATING = 5;
    public static final int MAX_COMMENT_LENGTH = 500;

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Column(name = "order_id", updatable = false, nullable = false)
    private UUID orderId;

    @Column(name = "tracking_link_id", updatable = false, nullable = false)
    private UUID trackingLinkId;

    @Column(name = "rating", updatable = false, nullable = false)
    private short rating;

    @Column(name = "comment", updatable = false)
    private String comment;

    @Column(name = "created_at", updatable = false, nullable = false)
    private OffsetDateTime createdAt;

    protected DeliverySurvey() {
        // JPA
    }

    public static DeliverySurvey submit(UUID companyId, UUID orderId, UUID trackingLinkId, int rating, String comment,
            OffsetDateTime at) {
        if (rating < MIN_RATING || rating > MAX_RATING) {
            throw new IllegalArgumentException("a rating is between 1 and 5");
        }
        String trimmed = comment == null || comment.isBlank() ? null : comment.strip();
        if (trimmed != null && trimmed.length() > MAX_COMMENT_LENGTH) {
            throw new IllegalArgumentException("a comment is at most 500 characters");
        }
        DeliverySurvey survey = new DeliverySurvey();
        survey.companyId = Objects.requireNonNull(companyId, "companyId");
        survey.orderId = Objects.requireNonNull(orderId, "orderId");
        survey.trackingLinkId = Objects.requireNonNull(trackingLinkId, "trackingLinkId");
        survey.rating = (short) rating;
        survey.comment = trimmed;
        survey.createdAt = Objects.requireNonNull(at, "at");
        return survey;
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

    public UUID trackingLinkId() {
        return trackingLinkId;
    }

    public int rating() {
        return rating;
    }

    public String comment() {
        return comment;
    }

    public OffsetDateTime createdAt() {
        return createdAt;
    }
}
