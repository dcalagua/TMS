package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.domain.TrackingWidget;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Company-scoped persistence for {@link TrackingWidget} (V86). The anonymous "which company is this key?"
 * is not here: it is {@link TrackingWidgetDirectory}, alone, like the tracking token's.
 */
public interface TrackingWidgetRepository extends JpaRepository<TrackingWidget, UUID> {

    Optional<TrackingWidget> findByCompanyId(UUID companyId);

    Optional<TrackingWidget> findByIdAndCompanyId(UUID id, UUID companyId);
}
