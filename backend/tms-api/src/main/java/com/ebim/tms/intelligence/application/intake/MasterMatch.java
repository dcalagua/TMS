package com.ebim.tms.intelligence.application.intake;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * How one reference the text made to a master (an origin, a destination, a material) was resolved
 * against the company's own masters - by Java, never by the model.
 *
 * @param status {@link Status#RESOLVED} (one master, {@link #id}/{@link #code}/{@link #name} set),
 *     {@link Status#AMBIGUOUS} (several plausible, see {@link #candidates}) or {@link Status#UNKNOWN}
 * @param query what the text said, as the model read it ("Tottus Megaplaza", "T-045")
 * @param matchedBy how a RESOLVED match was found: {@link MatchedBy#CODE} (exact code),
 *     {@link MatchedBy#NAME} (normalised name similarity) or {@link MatchedBy#ONLY_ONE} (the text
 *     named none and the company has exactly one usable)
 * @param score 0..1 - 1 for an exact code; the similarity otherwise
 * @param candidates for AMBIGUOUS, the best few to pick from, best first; empty otherwise
 */
@DeclaredNullability
public record MasterMatch(
        Status status,
        String query,
        @Nullable MatchedBy matchedBy,
        @Nullable UUID id,
        @Nullable String code,
        @Nullable String name,
        double score,
        List<Candidate> candidates) {

    public enum Status {
        RESOLVED,
        AMBIGUOUS,
        UNKNOWN
    }

    public enum MatchedBy {
        CODE,
        NAME,
        ONLY_ONE
    }

    /** One master the person may pick. {@code id} is null for a material (they are keyed by code). */
    @DeclaredNullability
    public record Candidate(@Nullable UUID id, String code, @Nullable String name, double score) {
    }

    public MasterMatch {
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        score = Math.round(score * 100) / 100.0;
    }

    static MasterMatch resolved(String query, MatchedBy by, UUID id, String code, String name, double score) {
        return new MasterMatch(Status.RESOLVED, query, by, id, code, name, score, List.of());
    }

    static MasterMatch ambiguous(String query, List<Candidate> candidates) {
        return new MasterMatch(Status.AMBIGUOUS, query, null, null, null, null,
                candidates.isEmpty() ? 0 : candidates.get(0).score(), candidates);
    }

    static MasterMatch unknown(String query) {
        return new MasterMatch(Status.UNKNOWN, query, null, null, null, null, 0, List.of());
    }

    public boolean isResolved() {
        return status == Status.RESOLVED;
    }
}
