package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.DriverScorecardView.CarrierRollup;
import com.ebim.tms.planning.application.DriverScorecardView.CodFigure;
import com.ebim.tms.planning.application.DriverScorecardView.DriverRow;
import com.ebim.tms.planning.application.DriverScorecardView.FailureReasonCount;
import com.ebim.tms.planning.domain.KpiRate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The driver scorecard's arithmetic (ADR-041 section 2), pure: per-trip facts in, rows out. Every rate
 * goes through {@link KpiRate}, so an empty denominator is null and never 0 %; the score is the mean of
 * the rates that exist, so a driver is not punished for a measure nobody took.
 */
public final class DriverScorecardCalculator {

    private DriverScorecardCalculator() {
    }

    /**
     * What one trip contributes.
     *
     * @param loadCheck null when the driver did no load check on it
     * @param ratings the customer's ratings of the orders it handed over
     * @param drivenKm null when its positions draw nothing
     */
    public record TripFacts(UUID tripId, UUID driverId, UUID carrierId, long stops, long arrivalsMeasured,
            long arrivalsOnTime, long windowsHit, long deliveries, long delivered, long partial, long failed,
            long notAttempted, long handovers, long withPhoto, long withSignature, long complete, Boolean loadCheck,
            long loadLines, List<Integer> ratings, BigDecimal plannedKm, BigDecimal drivenKm) {

        public TripFacts {
            ratings = ratings == null ? List.of() : List.copyOf(ratings);
        }
    }

    /** Who a driver is, for display. */
    public record DriverIdentity(String code, String name, UUID carrierId) {
    }

    /** One driver's cash on delivery in one currency. */
    public record CodFacts(UUID driverId, String currency, long orders, BigDecimal due, BigDecimal covered) {
    }

    /**
     * @param cod null when the caller may not see cash on delivery
     * @return ranked rows: by score, best first; drivers with no score last, by trips
     */
    public static List<DriverRow> drivers(List<TripFacts> trips, Map<UUID, DriverIdentity> identities,
            Map<UUID, String> carrierNames, Map<UUID, List<FailureReasonCount>> failureReasons,
            List<CodFacts> cod) {
        Map<UUID, List<TripFacts>> byDriver = trips.stream()
                .collect(Collectors.groupingBy(TripFacts::driverId, LinkedHashMap::new, Collectors.toList()));
        Map<UUID, List<CodFacts>> codByDriver = cod == null ? null
                : cod.stream().collect(Collectors.groupingBy(CodFacts::driverId));
        List<DriverRow> rows = new ArrayList<>();
        byDriver.forEach((driverId, own) -> {
            DriverIdentity identity = identities.get(driverId);
            UUID carrierId = identity != null ? identity.carrierId()
                    : own.stream().map(TripFacts::carrierId).filter(Objects::nonNull).findFirst().orElse(null);
            long stops = sum(own, TripFacts::stops);
            long measured = sum(own, TripFacts::arrivalsMeasured);
            long onTime = sum(own, TripFacts::arrivalsOnTime);
            long hit = sum(own, TripFacts::windowsHit);
            long deliveries = sum(own, TripFacts::deliveries);
            long delivered = sum(own, TripFacts::delivered);
            long partial = sum(own, TripFacts::partial);
            long failed = sum(own, TripFacts::failed);
            long notAttempted = sum(own, TripFacts::notAttempted);
            long handovers = sum(own, TripFacts::handovers);
            long complete = sum(own, TripFacts::complete);
            List<Integer> ratings = own.stream().flatMap(trip -> trip.ratings().stream()).toList();
            List<TripFacts> kmMeasured = own.stream()
                    .filter(trip -> trip.plannedKm() != null && trip.drivenKm() != null).toList();
            BigDecimal plannedKm = kmMeasured.isEmpty() ? null
                    : kmMeasured.stream().map(TripFacts::plannedKm).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal drivenKm = kmMeasured.isEmpty() ? null
                    : kmMeasured.stream().map(TripFacts::drivenKm).reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal onTimePercent = KpiRate.percent(onTime, measured);
            BigDecimal inWindowPercent = KpiRate.percent(hit, measured);
            BigDecimal successPercent = KpiRate.percent(delivered, deliveries - notAttempted);
            BigDecimal podPercent = KpiRate.percent(complete, handovers);
            BigDecimal surveyAverage = average(ratings);
            List<CodFigure> codFigures = codByDriver == null ? null
                    : codByDriver.getOrDefault(driverId, List.of()).stream()
                            .map(facts -> new CodFigure(facts.currency(), facts.orders(), facts.due(), facts.covered(),
                                    facts.covered().subtract(facts.due())))
                            .sorted(Comparator.comparing(CodFigure::currency))
                            .toList();

            rows.add(new DriverRow(driverId, identity == null ? null : identity.code(),
                    identity == null ? null : identity.name(), carrierId,
                    carrierId == null ? null : carrierNames.get(carrierId), own.size(), stops, measured, onTime,
                    onTimePercent, measured, hit, inWindowPercent, deliveries, delivered, partial, failed,
                    notAttempted, successPercent, failureReasons.getOrDefault(driverId, List.of()),
                    own.stream().filter(trip -> trip.loadCheck() != null).count(),
                    own.stream().filter(trip -> Boolean.TRUE.equals(trip.loadCheck())).count(),
                    sum(own, TripFacts::loadLines), handovers, sum(own, TripFacts::withPhoto),
                    sum(own, TripFacts::withSignature), complete, podPercent, ratings.size(), surveyAverage,
                    kmMeasured.size(), plannedKm, drivenKm, deviation(plannedKm, drivenKm), codFigures,
                    score(onTimePercent, inWindowPercent, successPercent, podPercent, surveyAverage), null));
        });
        return rank(rows);
    }

    /** Rows sorted by score and numbered; a driver with no score has no rank. */
    static List<DriverRow> rank(List<DriverRow> rows) {
        List<DriverRow> sorted = new ArrayList<>(rows);
        sorted.sort(Comparator.comparing((DriverRow row) -> row.score() == null)
                .thenComparing(DriverRow::score, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(DriverRow::trips, Comparator.reverseOrder())
                .thenComparing(row -> row.driverName() == null ? "" : row.driverName(), String.CASE_INSENSITIVE_ORDER));
        List<DriverRow> ranked = new ArrayList<>(sorted.size());
        int rank = 0;
        for (DriverRow row : sorted) {
            Integer position = row.score() == null ? null : ++rank;
            ranked.add(new DriverRow(row.driverId(), row.driverCode(), row.driverName(), row.carrierId(),
                    row.carrierName(), row.trips(), row.stops(), row.arrivalsMeasured(), row.arrivalsOnTime(),
                    row.onTimePercent(), row.windowsMeasured(), row.windowsHit(), row.inWindowPercent(),
                    row.deliveries(), row.delivered(), row.partial(), row.failed(), row.notAttempted(),
                    row.deliverySuccessPercent(), row.failureReasons(), row.loadChecks(),
                    row.loadChecksWithDiscrepancy(), row.loadDiscrepancyLines(), row.podHandovers(),
                    row.podWithPhoto(), row.podWithSignature(), row.podComplete(), row.podCompletePercent(),
                    row.surveys(), row.surveyAverage(), row.kmTripsMeasured(), row.plannedKm(), row.drivenKm(),
                    row.kmDeviationPercent(), row.cod(), row.score(), position));
        }
        return ranked;
    }

    /** Per carrier: the counts summed and the rates recomputed from them - never an average of averages. */
    public static List<CarrierRollup> carriers(List<DriverRow> drivers) {
        Map<UUID, List<DriverRow>> byCarrier = new LinkedHashMap<>();
        drivers.forEach(row -> byCarrier.computeIfAbsent(row.carrierId(), key -> new ArrayList<>()).add(row));
        List<CarrierRollup> rollups = new ArrayList<>();
        byCarrier.forEach((carrierId, rows) -> {
            long measured = rows.stream().mapToLong(DriverRow::arrivalsMeasured).sum();
            long deliveries = rows.stream().mapToLong(row -> row.deliveries() - row.notAttempted()).sum();
            long handovers = rows.stream().mapToLong(DriverRow::podHandovers).sum();
            long surveys = rows.stream().mapToLong(DriverRow::surveys).sum();
            BigDecimal surveyAverage = surveys == 0 ? null
                    : rows.stream().filter(row -> row.surveyAverage() != null)
                            .map(row -> row.surveyAverage().multiply(BigDecimal.valueOf(row.surveys())))
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                            .divide(BigDecimal.valueOf(surveys), 2, RoundingMode.HALF_UP);
            BigDecimal onTime = KpiRate.percent(rows.stream().mapToLong(DriverRow::arrivalsOnTime).sum(), measured);
            BigDecimal inWindow = KpiRate.percent(rows.stream().mapToLong(DriverRow::windowsHit).sum(), measured);
            BigDecimal success = KpiRate.percent(rows.stream().mapToLong(DriverRow::delivered).sum(), deliveries);
            BigDecimal pod = KpiRate.percent(rows.stream().mapToLong(DriverRow::podComplete).sum(), handovers);
            rollups.add(new CarrierRollup(carrierId, rows.get(0).carrierName(), rows.size(),
                    rows.stream().mapToLong(DriverRow::trips).sum(), rows.stream().mapToLong(DriverRow::stops).sum(),
                    onTime, inWindow, success, pod, surveyAverage, score(onTime, inWindow, success, pod, surveyAverage)));
        });
        rollups.sort(Comparator.comparing(CarrierRollup::score, Comparator.nullsLast(Comparator.reverseOrder())));
        return rollups;
    }

    /** The mean of the rates that exist, the survey read as a percentage (5 = 100 %). */
    static BigDecimal score(BigDecimal onTime, BigDecimal inWindow, BigDecimal success, BigDecimal pod,
            BigDecimal surveyAverage) {
        List<BigDecimal> parts = Stream.of(onTime, inWindow, success, pod,
                        surveyAverage == null ? null : surveyAverage.multiply(BigDecimal.valueOf(20)))
                .filter(Objects::nonNull).toList();
        if (parts.isEmpty()) {
            return null;
        }
        return parts.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(parts.size()), KpiRate.SCALE, RoundingMode.HALF_UP);
    }

    static BigDecimal average(List<Integer> ratings) {
        if (ratings.isEmpty()) {
            return null;
        }
        return BigDecimal.valueOf(ratings.stream().mapToInt(Integer::intValue).sum())
                .divide(BigDecimal.valueOf(ratings.size()), 2, RoundingMode.HALF_UP);
    }

    /** Driven against planned in percent; null without both or with nothing planned. */
    static BigDecimal deviation(BigDecimal planned, BigDecimal driven) {
        if (planned == null || driven == null || planned.signum() == 0) {
            return null;
        }
        return driven.subtract(planned).multiply(BigDecimal.valueOf(100))
                .divide(planned, KpiRate.SCALE, RoundingMode.HALF_UP);
    }

    private static long sum(List<TripFacts> trips, java.util.function.ToLongFunction<TripFacts> field) {
        return trips.stream().mapToLong(field).sum();
    }
}
