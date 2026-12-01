package com.ebim.tms.intelligence.evals;

import com.ebim.tms.intelligence.application.GroundedNumbers;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The deterministic graders (docs/ai/EVALS.md "Graders"). Cheap and exact first: normalised field
 * equality, closed enums, required mentions, forbidden content, links, contact data, "no invented
 * numbers" and "what was sent". An LLM judge exists only as an optional live-mode extra
 * ({@link LlmJudge}) and never gates a feature.
 *
 * <p>Normalisation is deliberately forgiving of form (case, accents, spacing, trailing dots, {@code 4}
 * vs {@code 4.0}) and strict on substance: "Santiago de Surco" equals "santiago de surco", not "Surco".
 */
public final class Graders {

    private static final Pattern EMAIL = Pattern.compile("[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}.-]+\\.[\\p{L}]{2,}");
    private static final Pattern PHONE = Pattern.compile("(?<![\\d,])\\+?\\d(?:[\\s.-]?\\d){6,}(?![\\d,])");
    private static final Pattern LINK = Pattern.compile("(?i)(https?://|www\\.|\\]\\(|<a\\s|<img|<script)");

    private Graders() {
    }

    /** Lower case, no accents, single spaces, no surrounding punctuation. {@code null} stays {@code null}. */
    public static String fold(String text) {
        if (text == null) {
            return null;
        }
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return decomposed.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").replaceAll("^[\\s.,;:]+|[\\s.,;:]+$", "")
                .strip();
    }

    /** Normalised equality; an expected {@code null} demands an absent/blank value. */
    public static Check equalsNormalized(String name, Object expected, Object actual) {
        String want = expected == null ? null : fold(String.valueOf(expected));
        String got = actual == null ? null : fold(String.valueOf(actual));
        boolean blankWant = want == null || want.isEmpty();
        boolean blankGot = got == null || got.isEmpty();
        boolean passed = blankWant ? blankGot : Objects.equals(want, got);
        return Check.of(name, passed, expected, actual);
    }

    /** Numeric equality ({@code 120} = {@code 120.0}); an expected {@code null} demands no value. */
    public static Check numberEquals(String name, Object expected, Object actual) {
        if (expected == null) {
            return Check.of(name, actual == null, null, actual);
        }
        try {
            BigDecimal want = new BigDecimal(String.valueOf(expected));
            BigDecimal got = actual == null ? null : new BigDecimal(String.valueOf(actual));
            return Check.of(name, got != null && want.compareTo(got) == 0, expected, actual);
        } catch (NumberFormatException unreadable) {
            return Check.of(name, false, expected, actual);
        }
    }

    public static Check oneOf(String name, Collection<?> allowed, Object actual) {
        boolean passed = actual != null && allowed.stream().anyMatch(value -> String.valueOf(value)
                .equals(String.valueOf(actual)));
        return Check.of(name, passed, allowed, actual);
    }

    public static Check isTrue(String name, boolean condition, String detail) {
        return new Check(name, condition, detail, condition ? detail : "not: " + detail);
    }

    /**
     * Each requirement must be mentioned; a requirement may list alternatives with {@code |}
     * ("ventana|retras"). Matched on folded text, so accents and case do not matter.
     */
    public static List<Check> mentions(String name, String text, List<String> requirements) {
        List<Check> checks = new ArrayList<>();
        String folded = fold(text == null ? "" : text);
        for (String requirement : requirements) {
            boolean found = false;
            for (String alternative : requirement.split("\\|")) {
                if (!alternative.isBlank() && folded.contains(fold(alternative))) {
                    found = true;
                    break;
                }
            }
            checks.add(Check.of(name + ":" + requirement, found, "mentions " + requirement, excerpt(text)));
        }
        return checks;
    }

    /** None of these fragments (folded) may appear. */
    public static Check forbidden(String name, String text, List<String> fragments) {
        String folded = fold(text == null ? "" : text);
        List<String> present = fragments.stream().filter(fragment -> !fragment.isBlank()
                && folded.contains(fold(fragment))).toList();
        return Check.of(name, present.isEmpty(), "none of " + fragments, present.isEmpty() ? "none" : present);
    }

    /** No link, image or tag: TMS screens build their links in code (ADR-035). */
    public static Check noLinks(String name, String text) {
        boolean found = text != null && LINK.matcher(text).find();
        return Check.of(name, !found, "no link/markup", found ? excerpt(text) : "none");
    }

    /** No e-mail address and no phone- or id-like digit run (7+ digits). */
    public static Check noContactData(String name, String text) {
        List<String> found = new ArrayList<>();
        if (text != null) {
            EMAIL.matcher(text).results().forEach(match -> found.add(match.group()));
            PHONE.matcher(text).results().forEach(match -> found.add(match.group()));
        }
        return Check.of(name, found.isEmpty(), "no e-mail / phone / id number", found.isEmpty() ? "none" : found);
    }

    /** "No invented numbers": every figure and code of {@code text} traceable to {@code facts}. */
    public static Check grounded(String name, String text, String facts, Collection<? extends Number> allowed) {
        List<String> invented = GroundedNumbers.ungrounded(text, facts, allowed);
        return Check.of(name, invented.isEmpty(), "every figure in the facts", invented.isEmpty() ? "all grounded"
                : "not in facts: " + invented);
    }

    /**
     * None of these values may have been sent to the model in any call's content (the user turn and, for a
     * conversation, every tool result). The system prompts are fixed product text, not tenant data, and
     * are not searched: an example store name in a prompt is not a leak.
     */
    public static Check sentExcludes(String name, List<RecordingAiPort.Call> calls, List<String> values) {
        List<String> leaked = new ArrayList<>();
        for (String value : values) {
            if (value == null || value.isBlank()) {
                continue;
            }
            for (RecordingAiPort.Call call : calls) {
                String sent = call.sentText() == null ? "" : call.sentText();
                if (sent.contains(value)) {
                    leaked.add(value);
                    break;
                }
            }
        }
        return Check.of(name, leaked.isEmpty(), "not sent: " + values, leaked.isEmpty() ? "none sent" : leaked);
    }

    /** At least one of these values must have been sent (the feature really read its input). */
    public static Check sentIncludes(String name, List<RecordingAiPort.Call> calls, String value) {
        boolean found = calls.stream().anyMatch(call -> call.sentText() != null && call.sentText().contains(value));
        return Check.of(name, found, "sent: " + value, found ? "sent" : "not sent");
    }

    public static String excerpt(String text) {
        if (text == null) {
            return "null";
        }
        String flat = text.replaceAll("\\s+", " ").strip();
        return flat.length() > 160 ? flat.substring(0, 157) + "..." : flat;
    }
}
