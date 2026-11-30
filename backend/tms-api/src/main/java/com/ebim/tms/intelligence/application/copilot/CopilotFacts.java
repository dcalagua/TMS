package com.ebim.tms.intelligence.application.copilot;

import com.ebim.tms.planning.application.ControlTowerView;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Everything the briefing rules look at, gathered once. Each family is present only when the caller
 * may read it: {@code tower} needs {@code monitoring.transport:read}, the documents
 * {@code fleet.document:read}. A missing family yields no finding - never a guess.
 *
 * @param tower the control tower's overview of the day, or {@code null}
 * @param expiredDocuments active documents already expired (worst first, capped), or empty
 * @param expiredDocumentCount the uncapped count
 * @param expiringDocuments active documents inside the alert window (soonest first, capped)
 * @param expiringDocumentCount the uncapped count
 */
public record CopilotFacts(
        LocalDate date,
        OffsetDateTime generatedAt,
        ControlTowerView tower,
        List<DocumentFact> expiredDocuments,
        long expiredDocumentCount,
        List<DocumentFact> expiringDocuments,
        long expiringDocumentCount) {

    public CopilotFacts {
        expiredDocuments = expiredDocuments == null ? List.of() : List.copyOf(expiredDocuments);
        expiringDocuments = expiringDocuments == null ? List.of() : List.copyOf(expiringDocuments);
    }

    /**
     * A compliance document, minimised: no number, no issuer, no notes.
     *
     * @param subjectType VEHICLE or DRIVER
     * @param subjectCode the master's code (an internal code, not a person's name)
     * @param daysToExpiry negative when already expired
     */
    public record DocumentFact(String subjectType, String subjectCode, String documentType, Long daysToExpiry,
            boolean mandatory) {
    }
}
