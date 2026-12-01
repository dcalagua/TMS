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

    /**
     * The one deliberately unscoped read: a signed GPS webhook names its connection in the path before
     * any company is known, and the connection is what tells the company (ADR-007 addendum). Callers
     * must verify the HMAC before trusting anything else about the row. Listed in
     * {@code TenantScopedRepositoryTest.DELIBERATELY_UNSCOPED_FINDERS}.
     */
    @org.springframework.data.jpa.repository.Query("select c from GpsProviderConnection c where c.id = :id")
    Optional<GpsProviderConnection> findWebhookTargetById(
            @org.springframework.data.repository.query.Param("id") UUID id);

    boolean existsByCompanyIdAndDisplayNameIgnoreCase(UUID companyId, String displayName);

    boolean existsByCompanyIdAndDisplayNameIgnoreCaseAndIdNot(UUID companyId, String displayName, UUID id);
}
