package com.ebim.tms.intelligence.application.intake;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Resolves what the text said about a place or a material against the company's masters. This is
 * the deterministic half of IA-4: the model only <em>reads</em> ("the email says Tottus Megaplaza"),
 * Java decides which master that is, or says it cannot.
 *
 * <ol>
 *   <li>An exact code (case-insensitive) wins outright - score 1.</li>
 *   <li>Otherwise the masters whose code or name contains one of the query's longest words are
 *       scored by {@link TextSimilarity}. One clear winner ({@value #RESOLVE_AT} or more and
 *       {@value #CLEAR_MARGIN} ahead of the next) is RESOLVED; plausible ones
 *       ({@value #CANDIDATE_AT} or more) make it AMBIGUOUS with the best {@value #MAX_CANDIDATES}
 *       to pick from; nothing plausible is UNKNOWN.</li>
 *   <li>An origin the text does not name resolves to the company's only origin, when it has
 *       exactly one; otherwise the person picks one of them.</li>
 * </ol>
 */
final class MasterResolver {

    static final double RESOLVE_AT = 0.8;
    static final double CLEAR_MARGIN = 0.15;
    static final double CANDIDATE_AT = 0.45;
    static final int MAX_CANDIDATES = 5;
    private static final int SEARCH_TERMS = 3;
    private static final int SEARCH_LIMIT = 50;
    private static final int ORIGIN_CHOICES = 10;

    private final IntakeMasters masters;
    private final Map<String, IntakeMasters.Entry> originCodes;
    private final Map<String, IntakeMasters.Entry> destinationCodes;
    private final Map<String, IntakeMasters.Entry> materialCodes;

    /**
     * Resolves the codes of the whole text in three batched reads up front, so a paste of thirty
     * orders costs three queries for its codes and not ninety.
     */
    MasterResolver(IntakeMasters masters, Set<String> originCodes, Set<String> destinationCodes,
            Set<String> materialCodes) {
        this.masters = masters;
        this.originCodes = masters.originsByCode(upper(originCodes));
        this.destinationCodes = masters.destinationsByCode(upper(destinationCodes));
        this.materialCodes = masters.materialsByCode(upper(materialCodes));
    }

    MasterMatch origin(String code, String name) {
        if (blank(code) && blank(name)) {
            List<IntakeMasters.Entry> all = masters.origins(ORIGIN_CHOICES);
            if (all.size() == 1) {
                IntakeMasters.Entry only = all.get(0);
                return MasterMatch.resolved("", MasterMatch.MatchedBy.ONLY_ONE, only.id(), only.code(), only.name(), 1);
            }
            if (all.isEmpty()) {
                return MasterMatch.unknown("");
            }
            return MasterMatch.ambiguous("", all.stream()
                    .map(entry -> new MasterMatch.Candidate(entry.id(), entry.code(), entry.name(), 0)).toList());
        }
        return resolve(code, name, originCodes, masters::searchOrigins);
    }

    MasterMatch destination(String code, String name) {
        return resolve(code, name, destinationCodes, masters::searchDestinations);
    }

    MasterMatch material(String code, String description) {
        return resolve(code, description, materialCodes, masters::searchMaterials);
    }

    private static MasterMatch resolve(String code, String name, Map<String, IntakeMasters.Entry> byCode,
            BiFunction<String, Integer, List<IntakeMasters.Entry>> search) {
        String query = blank(name) ? (code == null ? "" : code.strip()) : name.strip();
        if (!blank(code)) {
            IntakeMasters.Entry exact = byCode.get(code.strip().toUpperCase(Locale.ROOT));
            if (exact != null) {
                return MasterMatch.resolved(blank(name) ? code.strip() : query, MasterMatch.MatchedBy.CODE,
                        exact.id(), exact.code(), exact.name(), 1);
            }
        }
        if (blank(query)) {
            return MasterMatch.unknown("");
        }

        // Candidates: whatever contains one of the longest words of the name or of the code.
        Map<String, IntakeMasters.Entry> pool = new LinkedHashMap<>();
        List<String> terms = new ArrayList<>(TextSimilarity.searchTerms(name, SEARCH_TERMS));
        if (!blank(code)) {
            terms.add(0, code.strip());
        }
        for (String term : terms) {
            for (IntakeMasters.Entry entry : search.apply(term, SEARCH_LIMIT)) {
                pool.putIfAbsent(entry.code().toUpperCase(Locale.ROOT), entry);
            }
        }
        if (pool.isEmpty()) {
            return MasterMatch.unknown(query);
        }

        Function<IntakeMasters.Entry, Double> scorer = entry -> Math.max(
                blank(name) ? 0 : Math.max(TextSimilarity.score(name, entry.name()),
                        TextSimilarity.score(name, entry.code())),
                blank(code) ? 0 : Math.max(TextSimilarity.ratio(TextSimilarity.normalize(code),
                        TextSimilarity.normalize(entry.code())), TextSimilarity.score(code, entry.name())));
        List<MasterMatch.Candidate> ranked = pool.values().stream()
                .map(entry -> new MasterMatch.Candidate(entry.id(), entry.code(), entry.name(), scorer.apply(entry)))
                .sorted(Comparator.comparingDouble(MasterMatch.Candidate::score).reversed()
                        .thenComparing(MasterMatch.Candidate::code))
                .toList();

        MasterMatch.Candidate best = ranked.get(0);
        double runnerUp = ranked.size() > 1 ? ranked.get(1).score() : 0;
        if (best.score() >= RESOLVE_AT && best.score() - runnerUp >= CLEAR_MARGIN) {
            return MasterMatch.resolved(query, MasterMatch.MatchedBy.NAME, best.id(), best.code(), best.name(),
                    best.score());
        }
        List<MasterMatch.Candidate> plausible = ranked.stream().filter(candidate -> candidate.score() >= CANDIDATE_AT)
                .limit(MAX_CANDIDATES).toList();
        return plausible.isEmpty() ? MasterMatch.unknown(query) : MasterMatch.ambiguous(query, plausible);
    }

    private static Set<String> upper(Set<String> codes) {
        return codes.stream().filter(code -> !blank(code)).map(code -> code.strip().toUpperCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
