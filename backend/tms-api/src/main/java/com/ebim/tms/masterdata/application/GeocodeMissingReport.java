package com.ebim.tms.masterdata.application;

import com.ebim.tms.masterdata.domain.GeocodeDecision;
import com.ebim.tms.shared.geocoding.GeocodeCandidate;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What one bulk geocoding batch did (V79).
 *
 * @param provider       what answered, or {@code NONE}
 * @param available      false when geocoding is off - then nothing was examined
 * @param examined       how many locations this batch looked at
 * @param geocoded       how many received coordinates
 * @param ambiguous      how many have candidates a person must choose between
 * @param failed         how many could not be placed (no address, no match, provider down)
 * @param items          one line per examined location
 * @param nextAfterCode  pass back as {@code afterCode} to continue, or null when this was the last batch
 * @param remaining      locations still without coordinates after this batch's cursor
 */
@DeclaredNullability
public record GeocodeMissingReport(
        String provider,
        boolean available,
        int examined,
        int geocoded,
        int ambiguous,
        int failed,
        List<Item> items,
        @Nullable String nextAfterCode,
        long remaining) {

    /**
     * @param candidate the applied point for GEOCODED, the best proposal for AMBIGUOUS, null for FAILED
     */
    @DeclaredNullability
    public record Item(
            UUID locationId,
            String code,
            String name,
            GeocodeDecision.Outcome outcome,
            GeocodeDecision.Reason reason,
            @Nullable GeocodeCandidate candidate,
            int candidateCount) {
    }
}
