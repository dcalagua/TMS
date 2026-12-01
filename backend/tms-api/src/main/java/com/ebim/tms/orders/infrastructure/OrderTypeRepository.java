package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.domain.OrderType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** The company's order types (V94, ADR-042). Every finder names the company. */
public interface OrderTypeRepository extends JpaRepository<OrderType, UUID> {

    List<OrderType> findByCompanyIdOrderByCodeAsc(UUID companyId);

    Optional<OrderType> findByIdAndCompanyId(UUID id, UUID companyId);

    Optional<OrderType> findByCompanyIdAndCode(UUID companyId, String code);

    List<OrderType> findByCompanyIdAndIdIn(UUID companyId, Collection<UUID> ids);

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);
}
