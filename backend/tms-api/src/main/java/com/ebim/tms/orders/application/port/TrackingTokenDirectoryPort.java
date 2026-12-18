package com.ebim.tms.orders.application.port;

import java.util.Optional;
import java.util.UUID;

/**
 * Resolves a tracking token's hash to its link and tenant (ADR-029). Implemented in {@code infrastructure} over
 * JDBC.
 */
public interface TrackingTokenDirectoryPort {

    /** Which link and which tenant a token hash names. */
    record ResolvedLink(UUID linkId, UUID companyId) {
    }

    Optional<ResolvedLink> resolve(String tokenHash);
}
