package com.ebim.tms.intelligence.application.copilot;

import java.util.List;

/**
 * One deterministic finding: decided by a rule over facts the caller may read, ranked by severity
 * and size. The model never adds, removes or re-ranks one.
 *
 * @param count how many things it covers (the items list is capped; the count is not)
 * @param link where the whole finding is worked (a screen), for the "Ir" button
 * @param items the worst few, already sorted
 */
public record Finding(
        FindingCode code,
        FindingSeverity severity,
        long count,
        String link,
        List<FindingItem> items) {

    public Finding {
        items = List.copyOf(items);
    }

    /** Severity first, then size: two critical findings are told apart by how much they cover. */
    public long score() {
        return severity.weight() * 1_000_000L + Math.min(count, 999_999L);
    }
}
