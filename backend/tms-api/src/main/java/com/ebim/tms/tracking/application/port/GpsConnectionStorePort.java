package com.ebim.tms.tracking.application.port;

import com.ebim.tms.tracking.domain.GpsProviderConnection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a company's GPS provider connections are kept ({@code tms.gps_provider_connection}, V85).
 * Implemented in {@code infrastructure} over the JPA repository; the method names are the
 * repository's on purpose, so the query each one runs is obvious from the call site.
 */
public interface GpsConnectionStorePort {

    /** Every connection of the company, by display name. */
    List<GpsProviderConnection> findByCompanyIdOrderByDisplayNameAsc(UUID companyId);

    /** One connection, only if it belongs to the company. */
    Optional<GpsProviderConnection> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * A connection by id alone, for the signed webhook: the caller's company is not known until the
     * connection says whose it is, and the HMAC over the raw body is verified with its secret before
     * anything is trusted (ADR-007 addendum; allowed in {@code TenantScopedRepositoryTest}).
     */
    Optional<GpsProviderConnection> findWebhookTargetById(UUID id);

    boolean existsByCompanyIdAndDisplayNameIgnoreCase(UUID companyId, String displayName);

    boolean existsByCompanyIdAndDisplayNameIgnoreCaseAndIdNot(UUID companyId, String displayName, UUID id);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    GpsProviderConnection saveAndFlush(GpsProviderConnection connection);

    void delete(GpsProviderConnection connection);
}
