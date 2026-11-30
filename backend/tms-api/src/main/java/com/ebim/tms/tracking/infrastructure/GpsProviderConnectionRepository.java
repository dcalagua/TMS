package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.tracking.domain.GpsProviderConnection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * GPS vendor connections (V85). Every finder names the company, which is the rule every repository
 * keeps; {@link #findById(Object)} is used only by the webhook's authentication, which runs before
 * any company exists - it is how the company is <em>found</em> - and checks the signature next.
 */
public interface GpsProviderConnectionRepository extends JpaRepository<GpsProviderConnection, UUID> {

    List<GpsProviderConnection> findByCompanyIdOrderByDisplayNameAsc(UUID companyId);

    Optional<GpsProviderConnection> findByIdAndCompanyId(UUID id, UUID companyId);

    boolean existsByCompanyIdAndDisplayNameIgnoreCase(UUID companyId, String displayName);

    boolean existsByCompanyIdAndDisplayNameIgnoreCaseAndIdNot(UUID companyId, String displayName, UUID id);
}
