package com.ebim.tms.orders.application.port;

import com.ebim.tms.orders.domain.TrackingLink;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where customer tracking links are kept ({@code tms.tracking_link}). Implemented in
 * {@code infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface TrackingLinkStorePort {

    /**
     * Links of one order the office generated, neither revoked nor past their hard cap - the per-order
     * limit (ADR-029 T12). Links issued by the notification worker (V80) do not count: each lives in
     * one message the customer already holds, and the cap exists to bound a person's hand.
     */
    long countLive(UUID orderId, UUID companyId, OffsetDateTime now);

    Optional<TrackingLink> findByIdAndCompanyId(UUID id, UUID companyId);

    Optional<TrackingLink> findByIdAndOrderIdAndCompanyId(UUID id, UUID orderId, UUID companyId);

    List<TrackingLink> findByOrderIdAndCompanyIdOrderByCreatedAtDesc(UUID orderId, UUID companyId);

    /**
     * One more view, as one statement: no read-modify-write, no version bump, so concurrent views never
     * conflict with each other or with an office revocation. Touches only the two telemetry columns
     * {@code tms_app} may update for this purpose (V74 grants).
     */
    int recordView(UUID id, UUID companyId, OffsetDateTime at);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TrackingLink saveAndFlush(TrackingLink entity);
}
