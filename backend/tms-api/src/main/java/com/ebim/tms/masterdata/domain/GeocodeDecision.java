package com.ebim.tms.masterdata.domain;

import com.ebim.tms.shared.geocoding.GeoPrecision;
import com.ebim.tms.shared.geocoding.GeocodeCandidate;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.reference.GeoPoint;
import java.math.BigDecimal;
import java.util.List;

/**
 * Whether a geocoder's answer is good enough to write onto a location without a person choosing
 * (migration V79, the bulk "geocode what is missing").
 *
 * <p><b>Conservative on purpose.</b> A wrong point is worse than no point: no point shows up as
 * "unmeasurable" on the trip and the planner fixes it; a wrong point is routed, sequenced and
 * priced as if it were right. So the bulk job applies only what it could defend, and everything else
 * is reported for a person to resolve in the location drawer, where the candidates are on a map.
 *
 * <ol>
 *   <li>No answer, or the provider unavailable: {@link Outcome#FAILED}.</li>
 *   <li>The best match coarser than {@link #COARSEST_AUTOMATIC} - the centre of a district is not
 *       where the truck stops: {@link Outcome#AMBIGUOUS}.</li>
 *   <li>Another candidate fine enough to be a real address, more than {@link #SAME_PLACE_KM} away
 *       and nearly as trusted ({@link #CONFIDENCE_MARGIN}): two different places answer to that
 *       address, and choosing is a person's job - {@link Outcome#AMBIGUOUS}.</li>
 *   <li>Otherwise the best match: {@link Outcome#GEOCODED}.</li>
 * </ol>
 *
 * <p>Pure: no clock, no repository. The same answer always gives the same verdict.
 */
public final class GeocodeDecision {

    /** The coarsest match applied without a person: a street. */
    public static final GeoPrecision COARSEST_AUTOMATIC = GeoPrecision.STREET;

    /** Two candidates closer than this are the same place described twice. */
    public static final BigDecimal SAME_PLACE_KM = new BigDecimal("1.0");

    /** A rival within this much confidence of the best is a real alternative. */
    public static final BigDecimal CONFIDENCE_MARGIN = new BigDecimal("0.10");

    public enum Outcome { GEOCODED, AMBIGUOUS, FAILED }

    /** Why the verdict is what it is - a code the screen translates. */
    public enum Reason { MATCHED, PROVIDER_UNAVAILABLE, NOT_FOUND, NO_ADDRESS, LOW_PRECISION, MULTIPLE_MATCHES }

    /**
     * @param chosen the candidate to apply for {@link Outcome#GEOCODED}; the best one, for a person
     *               to look at, for {@link Outcome#AMBIGUOUS}; null for {@link Outcome#FAILED}
     */
    public record Verdict(Outcome outcome, Reason reason, GeocodeCandidate chosen, int candidateCount) {}

    private GeocodeDecision() {}

    public static Verdict decide(GeocodeResult result) {
        if (result == null || result.status() == GeocodeResult.Status.UNAVAILABLE) {
            return new Verdict(Outcome.FAILED, Reason.PROVIDER_UNAVAILABLE, null, 0);
        }
        List<GeocodeCandidate> candidates = result.candidates();
        if (candidates.isEmpty()) {
            return new Verdict(Outcome.FAILED, Reason.NOT_FOUND, null, 0);
        }
        GeocodeCandidate best = candidates.get(0);
        if (!best.precision().isAtLeast(COARSEST_AUTOMATIC)) {
            return new Verdict(Outcome.AMBIGUOUS, Reason.LOW_PRECISION, best, candidates.size());
        }
        GeoPoint bestPoint = new GeoPoint(best.latitude(), best.longitude());
        for (GeocodeCandidate rival : candidates.subList(1, candidates.size())) {
            boolean realAddress = rival.precision().isAtLeast(COARSEST_AUTOMATIC);
            boolean nearlyAsTrusted = rival.confidence().compareTo(best.confidence().subtract(CONFIDENCE_MARGIN)) >= 0;
            boolean elsewhere = bestPoint.greatCircleKmTo(new GeoPoint(rival.latitude(), rival.longitude()))
                    .compareTo(SAME_PLACE_KM) > 0;
            if (realAddress && nearlyAsTrusted && elsewhere) {
                return new Verdict(Outcome.AMBIGUOUS, Reason.MULTIPLE_MATCHES, best, candidates.size());
            }
        }
        return new Verdict(Outcome.GEOCODED, Reason.MATCHED, best, candidates.size());
    }
}
