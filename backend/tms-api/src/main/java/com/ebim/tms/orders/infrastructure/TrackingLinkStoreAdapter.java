package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.port.TrackingLinkStorePort;
import com.ebim.tms.orders.domain.TrackingLink;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link TrackingLinkStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TrackingLinkStoreAdapter implements TrackingLinkStorePort {

    private final TrackingLinkRepository links;

    public TrackingLinkStoreAdapter(TrackingLinkRepository links) {
        this.links = links;
    }

    @Override
    public long countLive(UUID orderId, UUID companyId, OffsetDateTime now) {
        return links.countLive(orderId, companyId, now);
    }

    @Override
    public Optional<TrackingLink> findByIdAndCompanyId(UUID id, UUID companyId) {
        return links.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<TrackingLink> findByIdAndOrderIdAndCompanyId(UUID id, UUID orderId, UUID companyId) {
        return links.findByIdAndOrderIdAndCompanyId(id, orderId, companyId);
    }

    @Override
    public List<TrackingLink> findByOrderIdAndCompanyIdOrderByCreatedAtDesc(UUID orderId, UUID companyId) {
        return links.findByOrderIdAndCompanyIdOrderByCreatedAtDesc(orderId, companyId);
    }

    @Override
    public int recordView(UUID id, UUID companyId, OffsetDateTime at) {
        return links.recordView(id, companyId, at);
    }

    @Override
    public TrackingLink saveAndFlush(TrackingLink entity) {
        return links.saveAndFlush(entity);
    }
}
