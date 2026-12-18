package com.ebim.tms.settlement.application.port;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** The freight-claim aggregates the services read. Implemented in {@code infrastructure} over JDBC. */
public interface FreightClaimQueriesPort {

    /** One status and currency of the company's claims: how many, how much, since when. */
    record StatusTotals(String status, String currency, long count, BigDecimal claimedAmount,
            BigDecimal acceptedAmount, OffsetDateTime oldestOpenedAt) {
    }

    /**
     * A penalty line that recovers a claim, on a carrier document that has not been rejected.
     *
     * @param lineAmount negative: a penalty is a deduction (V66)
     */
    record PenaltyApplication(UUID claimId, UUID invoiceId, String invoiceNumber, String invoiceStatus,
            UUID lineId, BigDecimal lineAmount) {
    }

    /** Everything not yet closed or cancelled, grouped - a company holds tens of claims, not thousands. */
    List<StatusTotals> activeTotals(UUID companyId);

    /** The opening time of every active claim, for the ageing buckets. */
    List<OffsetDateTime> activeOpenedAt(UUID companyId);

    /**
     * The live penalty lines referencing these claims. A rejected document recovered nothing, so its
     * lines are left out and the claim can be proposed again on the next one.
     */
    List<PenaltyApplication> penaltyApplications(UUID companyId, Collection<UUID> claimIds);
}
