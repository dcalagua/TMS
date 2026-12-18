package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.CostAllocationLine;
import com.ebim.tms.settlement.domain.CostAllocationRun;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Where cost-to-serve allocations are kept ({@code tms.cost_allocation_run}, its lines; ADR-026). Implemented in
 * {@code infrastructure} over JDBC.
 */
public interface CostAllocationStorePort {

    /** The current run of the trip, locked so two recalculations of it take turns. */
    Optional<CostAllocationRun> findCurrentForUpdate(UUID companyId, UUID tripId);

    /** The current run of each of these trips that has one. */
    Map<UUID, CostAllocationRun> findCurrent(UUID companyId, Collection<UUID> tripIds);

    /** Every version of the trip, newest first. */
    List<CostAllocationRun> findVersions(UUID companyId, UUID tripId);

    Optional<CostAllocationRun> findVersion(UUID companyId, UUID tripId, int version);

    /** The highest version the trip ever had, 0 for none. */
    int lastVersion(UUID companyId, UUID tripId);

    /** The only update a run ever takes. */
    int supersede(UUID companyId, UUID runId, OffsetDateTime at);

    void insert(UUID companyId, CostAllocationRun run, List<CostAllocationLine> lines);

    List<CostAllocationLine> findLines(UUID companyId, UUID runId);

    /**
     * What the carrier's authorised documents billed for the trip, by currency: the sum of their lines
     * for it - net of VAT once a document is broken down (ADR-024), credit notes subtracting and debit
     * notes adding. Empty when no authorised document bills the trip.
     */
    Map<String, BigDecimal> invoicedByCurrency(UUID companyId, UUID tripId);
}
