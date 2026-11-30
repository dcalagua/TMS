package com.ebim.tms.intelligence.application.copilot;

import com.ebim.tms.planning.application.ControlTowerView;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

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
 * @param predictedRisks stops the delay-risk model (ADR-036) puts at MEDIUM or HIGH risk, riskiest
 *     first; empty when the caller may not read the tower or nothing is at risk
 */
public record CopilotFacts(
        LocalDate date,
        OffsetDateTime generatedAt,
        ControlTowerView tower,
        List<DocumentFact> expiredDocuments,
        long expiredDocumentCount,
        List<DocumentFact> expiringDocuments,
        long expiringDocumentCount,
        List<PredictedRisk> predictedRisks) {

    public CopilotFacts {
        expiredDocuments = expiredDocuments == null ? List.of() : List.copyOf(expiredDocuments);
        expiringDocuments = expiringDocuments == null ? List.of() : List.copyOf(expiringDocuments);
        predictedRisks = predictedRisks == null ? List.of() : List.copyOf(predictedRisks);
    }

    /** Facts without predictions - the shape before ADR-036. */
    public CopilotFacts(LocalDate date, OffsetDateTime generatedAt, ControlTowerView tower,
            List<DocumentFact> expiredDocuments, long expiredDocumentCount, List<DocumentFact> expiringDocuments,
            long expiringDocumentCount) {
        this(date, generatedAt, tower, expiredDocuments, expiredDocumentCount, expiringDocuments,
                expiringDocumentCount, List.of());
    }

    /**
     * A stop the delay-risk model (ADR-036) predicts may arrive after its window, minimised like
     * every other fact: a reference an operator uses, no names.
     *
     * @param reference          "SH-000123 #2 CLI-01" - shipment, stop sequence, destination code
     * @param probabilityPercent 0-100
     * @param band               MEDIUM or HIGH
     * @param provenance         HISTORY (learned) or RULE (no usable history)
     * @param factors            the top reasons in plain English, without names
     */
    public record PredictedRisk(UUID tripId, UUID stopId, String reference, long probabilityPercent, String band,
            String provenance, Long expectedDelayMinutes, List<String> factors) {

        public PredictedRisk {
            factors = factors == null ? List.of() : List.copyOf(factors);
        }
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
