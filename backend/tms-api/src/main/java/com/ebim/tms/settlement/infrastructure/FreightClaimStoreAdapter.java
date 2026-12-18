package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.FreightClaimStorePort;
import com.ebim.tms.settlement.domain.ClaimStatus;
import com.ebim.tms.settlement.domain.FreightClaim;
import com.ebim.tms.settlement.domain.RecoveryMethod;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/** {@link FreightClaimStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FreightClaimStoreAdapter implements FreightClaimStorePort {

    private final FreightClaimRepository claims;

    public FreightClaimStoreAdapter(FreightClaimRepository claims) {
        this.claims = claims;
    }

    @Override
    public List<FreightClaim> findByCompanyIdAndCarrierIdAndCurrencyAndRecoveryMethodAndStatusInOrderByDecidedAtAsc(
            UUID companyId, UUID carrierId, String currency, RecoveryMethod recoveryMethod,
            Collection<ClaimStatus> statuses) {
        return claims.findByCompanyIdAndCarrierIdAndCurrencyAndRecoveryMethodAndStatusInOrderByDecidedAtAsc(companyId,
                carrierId, currency, recoveryMethod, statuses);
    }

    @Override
    public List<FreightClaim> findByCompanyIdAndTripExceptionIdIn(UUID companyId, Collection<UUID> tripExceptionIds) {
        return claims.findByCompanyIdAndTripExceptionIdIn(companyId, tripExceptionIds);
    }

    @Override
    public List<FreightClaim> findByCompanyIdAndTripIdOrderByOpenedAtDesc(UUID companyId, UUID tripId) {
        return claims.findByCompanyIdAndTripIdOrderByOpenedAtDesc(companyId, tripId);
    }

    @Override
    public Optional<FreightClaim> findByIdAndCompanyId(UUID id, UUID companyId) {
        return claims.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<FreightClaim> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId) {
        return claims.findByIdAndCompanyIdForUpdate(id, companyId);
    }

    @Override
    public long nextClaimNumberValue() {
        return claims.nextClaimNumberValue();
    }

    @Override
    public FreightClaim saveAndFlush(FreightClaim entity) {
        return claims.saveAndFlush(entity);
    }

    @Override
    public PageResponse<FreightClaim> findPage(UUID companyId, Criteria criteria, List<SortTerm> order, int page,
            int size) {
        return SpringDataPages.response(claims.findAll(matching(companyId, criteria), SpringDataPages.request(page,
                size, order)), page, size);
    }

    @Override
    public List<FreightClaim> findFirst(UUID companyId, Criteria criteria, List<SortTerm> order, int limit) {
        return claims.findAll(matching(companyId, criteria), SpringDataPages.request(0, limit, order)).getContent();
    }

    private static Specification<FreightClaim> matching(UUID companyId, Criteria criteria) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("companyId"), companyId));
            if (criteria.statuses() != null && !criteria.statuses().isEmpty()) {
                predicates.add(root.get("status").in(List.copyOf(criteria.statuses())));
            }
            if (criteria.carrierId() != null) {
                predicates.add(cb.equal(root.get("carrierId"), criteria.carrierId()));
            }
            if (criteria.claimType() != null) {
                predicates.add(cb.equal(root.get("claimType"), criteria.claimType()));
            }
            if (criteria.tripId() != null) {
                predicates.add(cb.equal(root.get("tripId"), criteria.tripId()));
            }
            if (criteria.openedFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("openedAt"), criteria.openedFrom()));
            }
            if (criteria.openedBefore() != null) {
                predicates.add(cb.lessThan(root.get("openedAt"), criteria.openedBefore()));
            }
            if (criteria.claimNumberContains() != null && !criteria.claimNumberContains().isBlank()) {
                String pattern = "%" + criteria.claimNumberContains().trim().toUpperCase(Locale.ROOT) .replace("\\",
                        "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                predicates.add(cb.like(cb.upper(root.get("claimNumber")), pattern, '\\'));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
