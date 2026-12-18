package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.FreightAccrualStorePort;
import com.ebim.tms.settlement.domain.FreightAccrual;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/** {@link FreightAccrualStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FreightAccrualStoreAdapter implements FreightAccrualStorePort {

    private final FreightAccrualRepository accruals;

    public FreightAccrualStoreAdapter(FreightAccrualRepository accruals) {
        this.accruals = accruals;
    }

    @Override
    public List<FreightAccrual> claimOpen(UUID companyId, UUID afterId, int limit) {
        return accruals.claimOpen(companyId, afterId, limit);
    }

    @Override
    public List<UUID> findAccruedTripIds(UUID companyId, Collection<UUID> tripIds) {
        return accruals.findAccruedTripIds(companyId, tripIds);
    }

    @Override
    public List<FreightAccrual> findByCompanyIdAndIdIn(UUID companyId, Collection<UUID> ids) {
        return accruals.findByCompanyIdAndIdIn(companyId, ids);
    }

    @Override
    public Optional<FreightAccrual> findByIdAndCompanyId(UUID id, UUID companyId) {
        return accruals.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<FreightAccrual> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId) {
        return accruals.findByIdAndCompanyIdForUpdate(id, companyId);
    }

    @Override
    public List<UUID> findCompaniesWithOpenAccruals() {
        return accruals.findCompaniesWithOpenAccruals();
    }

    @Override
    public Optional<FreightAccrual> findForUpdate(UUID companyId, UUID tripId, String currency) {
        return accruals.findForUpdate(companyId, tripId, currency);
    }

    @Override
    public FreightAccrual save(FreightAccrual entity) {
        return accruals.save(entity);
    }

    @Override
    public FreightAccrual saveAndFlush(FreightAccrual entity) {
        return accruals.saveAndFlush(entity);
    }

    @Override
    public PageResponse<FreightAccrual> findPage(UUID companyId, Criteria criteria, List<SortTerm> order, int page,
            int size) {
        return SpringDataPages.response(
                accruals.findAll(matching(companyId, criteria), SpringDataPages.request(page, size, order)), page,
                size);
    }

    @Override
    public void lockTripForAccrual(UUID companyId, UUID tripId) {
        accruals.lockTripForAccrual(FreightAccrualRepository.tripLockName(companyId, tripId));
    }

    private static Specification<FreightAccrual> matching(UUID companyId, Criteria criteria) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("companyId"), companyId));
            if (criteria.serviceDateFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("serviceDate"), criteria.serviceDateFrom()));
            }
            if (criteria.serviceDateTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("serviceDate"), criteria.serviceDateTo()));
            }
            if (criteria.carrierId() != null) {
                predicates.add(cb.equal(root.get("carrierId"), criteria.carrierId()));
            }
            if (criteria.currency() != null) {
                predicates.add(cb.equal(root.get("currency"), criteria.currency()));
            }
            if (criteria.status() != null) {
                predicates.add(cb.equal(root.get("status"), criteria.status()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
