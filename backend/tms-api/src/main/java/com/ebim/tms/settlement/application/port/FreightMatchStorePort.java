package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.FreightMatch;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where freight match verdicts are kept ({@code tms.freight_match}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface FreightMatchStorePort {

    Optional<FreightMatch> findByCompanyIdAndCarrierInvoiceId(UUID companyId, UUID carrierInvoiceId);

    /** The batched sibling, so an invoice list shows every verdict in one query rather than one per row. */
    List<FreightMatch> findByCompanyIdAndCarrierInvoiceIdIn(UUID companyId, Collection<UUID> invoiceIds);

    FreightMatch save(FreightMatch entity);
}
