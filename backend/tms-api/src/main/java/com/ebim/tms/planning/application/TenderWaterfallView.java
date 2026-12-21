package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.TenderWaterfall;
import com.ebim.tms.planning.domain.TenderWaterfallCandidate;
import com.ebim.tms.planning.domain.WaterfallCandidateStatus;
import com.ebim.tms.planning.domain.WaterfallStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.MasterReference;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A tender waterfall as a screen reads it (migration V40).
 *
 * <p>The candidate list is the point. "Offered to three carriers" is a number; the list, in rank
 * order, with what each was quoted and what each said, is the answer to the question a dispatcher
 * actually asks - *who has already turned this down, and who is left*.
 *
 * @param attemptsUsed how many carriers have actually been offered the shipment
 * @param currentOfferLapsed whether the offer that is out has passed its deadline. Computed here
 *     rather than stored: a deadline is a moment, and a row that had to be updated to become true
 *     would be wrong for as long as nobody updated it
 */
@DeclaredNullability
public record TenderWaterfallView(
        UUID id,
        UUID tripId,
        WaterfallStatus status,
        int maxAttempts,
        int responseMinutes,
        int attemptsUsed,
        boolean currentOfferLapsed,
        boolean autoAdvance,
        @Nullable String outcomeNote,
        OffsetDateTime startedAt,
        @Nullable OffsetDateTime completedAt,
        List<CandidateView> candidates) {

    /**
     * One carrier's place on the list.
     *
     * @param quotedAmount what it was ranked on, or null when it had no applicable agreement. Null
     *     and zero are different: "no tariff entered" is not "free", which is why the ranking puts
     *     an unpriced carrier last rather than first
     */
    @DeclaredNullability
    public record CandidateView(
            int rank,
            UUID carrierId,
            @Nullable String carrierCode,
            @Nullable String carrierName,
            WaterfallCandidateStatus status,
            @Nullable BigDecimal quotedAmount,
            @Nullable String quotedCurrency,
            @Nullable UUID rateCardId,
            @Nullable UUID tenderId,
            @Nullable OffsetDateTime decidedAt) {
    }

    static TenderWaterfallView from(TenderWaterfall waterfall, Map<UUID, MasterReference> carriers) {
        List<CandidateView> candidates = waterfall.candidates().stream()
                .map(candidate -> toCandidateView(candidate, carriers.get(candidate.carrierId())))
                .toList();
        return new TenderWaterfallView(
                waterfall.id(),
                waterfall.tripId(),
                waterfall.status(),
                waterfall.maxAttempts(),
                waterfall.responseMinutes(),
                waterfall.attemptsUsed(),
                false,
                false,
                waterfall.outcomeNote(),
                waterfall.startedAt(),
                waterfall.completedAt(),
                candidates);
    }

    /** The same view, told whether the offer currently out has passed its deadline. */
    TenderWaterfallView withLapsed(boolean lapsed) {
        return new TenderWaterfallView(id, tripId, status, maxAttempts, responseMinutes, attemptsUsed,
                lapsed, autoAdvance, outcomeNote, startedAt, completedAt, candidates);
    }

    /**
     * Whether this installation advances lapsed offers on its own
     * ({@code tms.planning.tender-waterfall.auto-advance.enabled}, ITEM 10). A property of the
     * deployment, carried on the view so the card can say so instead of asking a dispatcher to click a
     * button a timer is about to press.
     */
    TenderWaterfallView withAutoAdvance(boolean enabled) {
        return new TenderWaterfallView(id, tripId, status, maxAttempts, responseMinutes, attemptsUsed,
                currentOfferLapsed, enabled, outcomeNote, startedAt, completedAt, candidates);
    }

    private static CandidateView toCandidateView(TenderWaterfallCandidate candidate, MasterReference carrier) {
        return new CandidateView(
                candidate.rank(),
                candidate.carrierId(),
                carrier == null ? null : carrier.code(),
                carrier == null ? null : carrier.name(),
                candidate.status(),
                candidate.quotedAmount(),
                candidate.quotedCurrency(),
                candidate.rateCardId(),
                candidate.tenderId(),
                candidate.decidedAt());
    }
}
