package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.TripTenderStorePort;
import com.ebim.tms.planning.domain.TenderStatus;
import com.ebim.tms.planning.domain.TripTender;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link TripTenderStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TripTenderStoreAdapter implements TripTenderStorePort {

    private final TripTenderRepository tenders;

    public TripTenderStoreAdapter(TripTenderRepository tenders) {
        this.tenders = tenders;
    }

    @Override
    public List<TenderStatusCount> countByStatusForRange(UUID companyId, LocalDate from, LocalDate to) {
        return tenders.countByStatusForRange(companyId, from, to);
    }

    @Override
    public List<TripTender> findByCompanyIdAndCarrierIdAndStatusOrderBySentAtAsc(UUID companyId, UUID carrierId,
            TenderStatus status) {
        return tenders.findByCompanyIdAndCarrierIdAndStatusOrderBySentAtAsc(companyId, carrierId, status);
    }

    @Override
    public Optional<TripTender> findByCompanyIdAndTripIdAndStatus(UUID companyId, UUID tripId, TenderStatus status) {
        return tenders.findByCompanyIdAndTripIdAndStatus(companyId, tripId, status);
    }

    @Override
    public List<TripTender> findByCompanyIdAndTripIdOrderByAttemptDesc(UUID companyId, UUID tripId) {
        return tenders.findByCompanyIdAndTripIdOrderByAttemptDesc(companyId, tripId);
    }

    @Override
    public Optional<TripTender> findByIdAndCompanyId(UUID id, UUID companyId) {
        return tenders.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<TripTender> findLive(UUID companyId, UUID tripId) {
        return tenders.findLive(companyId, tripId);
    }

    @Override
    public int maxAttempt(UUID tripId) {
        return tenders.maxAttempt(tripId);
    }

    @Override
    public TripTender saveAndFlush(TripTender entity) {
        return tenders.saveAndFlush(entity);
    }
}
