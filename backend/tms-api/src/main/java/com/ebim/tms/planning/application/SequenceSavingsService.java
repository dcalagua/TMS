package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What route sequence optimisation saved (V78, ADR-034), read for the AI hub's «Valor generado»
 * (ADR-035 addendum) - the same {@code sequence_baseline_km} / {@code sequence_result_km} pair the
 * trip workspace's «ahorro» shows. Read-only, company-scoped in the query and by RLS (ADR-005).
 * {@code intelligence} calls this service; it never reads planning's tables.
 */
@Service
public class SequenceSavingsService {

    /** A year and a day, like the other period reports. */
    static final long MAX_DAYS = 366;

    private final TripRepository tripRepository;

    public SequenceSavingsService(TripRepository tripRepository) {
        this.tripRepository = tripRepository;
    }

    /**
     * One row per planning day and vehicle with at least one trip whose stop order an optimiser set.
     *
     * @param vehicleId null for trips planned without a vehicle
     * @param savedKm sum over the trips that got shorter of (before - after); never negative
     */
    public record SequenceSaving(LocalDate planningDate, UUID vehicleId, long trips, BigDecimal baselineKm,
            BigDecimal resultKm, BigDecimal savedKm) {
    }

    @Transactional(readOnly = true)
    public List<SequenceSaving> optimizedTrips(CompanyScope scope, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new InvalidRequestException("'from' and 'to' are required and 'from' must not be after 'to'.");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw new InvalidRequestException("The period may span at most " + MAX_DAYS + " days.");
        }
        return tripRepository.sequenceSavings(scope.companyId(), from, to, TripStatus.CANCELLED).stream()
                .map(row -> new SequenceSaving(row.getPlanningDate(), row.getVehicleId(), row.getTrips(),
                        zero(row.getBaselineKm()), zero(row.getResultKm()), zero(row.getSavedKm())))
                .toList();
    }

    private static BigDecimal zero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
