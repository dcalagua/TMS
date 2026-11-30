package com.ebim.tms.intelligence.application.intake;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * How close a name written by a person (or read by the model out of an email) is to a master's
 * name. Deterministic and dependency-free, so the master resolution of IA-4 is the same answer on
 * every run and every replica, and is unit tested without a model.
 *
 * <p>Two measures, the larger wins: a token Dice coefficient where two tokens match when they are
 * nearly equal (so "Megaplasa" still matches "MEGAPLAZA"), and the Levenshtein ratio of the whole
 * normalised strings (for codes and one-word names).
 */
final class TextSimilarity {

    /** Words that name nothing on their own in a Peruvian / Latin American address book. */
    private static final Set<String> STOPWORDS = Set.of("de", "del", "la", "las", "el", "los", "y", "e", "en",
            "sa", "sac", "saa", "srl", "eirl", "s", "a", "c", "tienda", "local", "sede", "cliente", "the");

    /** Two tokens closer than this count as the same word. */
    private static final double TOKEN_MATCH = 0.8;

    private TextSimilarity() {
    }

    /** Lower case, no accents, letters and digits only, single spaces. */
    static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return decomposed.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim().replaceAll(" +", " ");
    }

    /** The meaningful words of a name, normalised, stop-words removed. */
    static List<String> tokens(String raw) {
        String normalized = normalize(raw);
        if (normalized.isEmpty()) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        for (String token : normalized.split(" ")) {
            if (!token.isEmpty() && !STOPWORDS.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    /** The search terms worth sending to a master's search box: the longest meaningful words. */
    static List<String> searchTerms(String raw, int max) {
        return tokens(raw).stream().filter(token -> token.length() >= 3).distinct()
                .sorted((left, right) -> Integer.compare(right.length(), left.length())).limit(max).toList();
    }

    /** 0..1, 1 meaning the same name once normalised. */
    static double score(String query, String candidate) {
        String left = normalize(query);
        String right = normalize(candidate);
        if (left.isEmpty() || right.isEmpty()) {
            return 0;
        }
        if (left.equals(right)) {
            return 1;
        }
        return Math.max(tokenDice(tokens(query), tokens(candidate)), ratio(left, right));
    }

    static double tokenDice(List<String> query, List<String> candidate) {
        if (query.isEmpty() || candidate.isEmpty()) {
            return 0;
        }
        boolean[] used = new boolean[candidate.size()];
        int matched = 0;
        for (String token : query) {
            int best = -1;
            double bestRatio = 0;
            for (int index = 0; index < candidate.size(); index++) {
                if (used[index]) {
                    continue;
                }
                double ratio = ratio(token, candidate.get(index));
                if (ratio > bestRatio) {
                    bestRatio = ratio;
                    best = index;
                }
            }
            if (best >= 0 && bestRatio >= TOKEN_MATCH) {
                used[best] = true;
                matched++;
            }
        }
        return 2.0 * matched / (query.size() + candidate.size());
    }

    /** 1 - Levenshtein distance / longer length. */
    static double ratio(String left, String right) {
        int longer = Math.max(left.length(), right.length());
        if (longer == 0) {
            return 1;
        }
        return 1.0 - (double) levenshtein(left, right) / longer;
    }

    private static int levenshtein(String left, String right) {
        int[] previous = new int[right.length() + 1];
        int[] current = new int[right.length() + 1];
        Arrays.setAll(previous, index -> index);
        for (int i = 1; i <= left.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= right.length(); j++) {
                int cost = left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[right.length()];
    }
}
