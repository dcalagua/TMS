package com.ebim.tms.intelligence.application.copilot;

import java.math.BigDecimal;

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
 */
public record FindingItem(
        String reference,
        String kind,
        Long metric,
        BigDecimal amount,
        String currency,
        String link) {
}
