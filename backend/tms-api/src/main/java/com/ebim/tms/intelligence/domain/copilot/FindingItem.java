package com.ebim.tms.intelligence.domain.copilot;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One thing a finding points at - a stop, a trip, an invoice difference, a document. Data, not
 * prose: the screen formats it in the reader's language.
 *
 * @param reference what it is, as an operator names it: a shipment number, "SH-000123 #2 CLI-01",
 *     a document type. Never a person's name, phone or address.
 * @param kind a sub-type when the finding groups several (exception type, blocker reason, advisory
 *     type, document type), or {@code null}
 * @param metric the number that ranks it (minutes past the window, days to expiry), or {@code null}
 * @param amount money involved, or {@code null}
 * @param link where to act, as an application path ({@code /trips/{id}})
 * @param factors why, for a predicted delay risk (ADR-036): the top contributing features in plain
 *     English for the narrating model, without names; empty for every other finding
 */
@DeclaredNullability
public record FindingItem(
        @Nullable String reference,
        @Nullable String kind,
        @Nullable Long metric,
        @Nullable BigDecimal amount,
        @Nullable String currency,
        String link,
        List<String> factors) {

    public FindingItem {
        factors = factors == null ? List.of() : List.copyOf(factors);
    }

    /** Every finding but a predicted delay risk: no factors. */
    public FindingItem(String reference, String kind, Long metric, BigDecimal amount, String currency, String link) {
        this(reference, kind, metric, amount, currency, link, List.of());
    }
}
