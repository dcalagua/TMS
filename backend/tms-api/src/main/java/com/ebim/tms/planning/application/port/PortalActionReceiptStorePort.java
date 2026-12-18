package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.PortalActionReceipt;
import java.util.Optional;
import java.util.UUID;

/**
 * Where the carrier portal's action receipts are kept ({@code tms.portal_action_receipt}). Implemented in
 * {@code infrastructure} over the JPA repository; the method names are the repository's on purpose, so the
 * query each one runs is obvious from the call site.
 */
public interface PortalActionReceiptStorePort {

    /** A retried portal request is found by who sent it and the key they sent (V70, ADR-018 section 5). */
    Optional<PortalActionReceipt> findByCompanyIdAndAppUserIdAndIdempotencyKey(UUID companyId, UUID appUserId,
            String idempotencyKey);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    PortalActionReceipt saveAndFlush(PortalActionReceipt entity);
}
