package com.ebim.tms.intelligence.application.documents;

import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * IA-2's answer: values for a person to confirm, never saved by this endpoint.
 *
 * @param fields what was read, by catalogue name, each with the model's confidence (0..1)
 * @param lines invoice lines, with the trip TMS found for each shipment reference
 * @param warnings deterministic remarks about the reading itself (low confidence, unreadable value,
 *     not the expected document)
 * @param crossChecks deterministic comparisons with the country's rules and TMS's data
 * @param notes the model's own remarks for the reviewer (model text: shown as such)
 * @param suggestedCarrierId the carrier whose tax id is the issuer's, for the invoice form
 */
@DeclaredNullability
public record DocumentExtractionView(
        ReadableDocumentType documentType,
        AiNarrationStatus aiStatus,
        @Nullable String aiModel,
        boolean aiCached,
        Map<String, FieldView> fields,
        List<LineView> lines,
        List<Warning> warnings,
        List<CrossCheck> crossChecks,
        List<String> notes,
        @Nullable UUID suggestedCarrierId,
        @Nullable String suggestedCarrierName,
        OffsetDateTime generatedAt) {

    @DeclaredNullability
    public record FieldView(String value, double confidence) {
    }

    @DeclaredNullability
    public record LineView(@Nullable String description, @Nullable String shipmentReference, @Nullable UUID tripId,
            @Nullable String shipmentNumber, @Nullable BigDecimal quantity, @Nullable BigDecimal unitAmount,
            @Nullable BigDecimal lineAmount) {
    }

    /**
     * @param field the field it is about, or {@code null} for the whole document
     */
    @DeclaredNullability
    public record Warning(WarningCode code, @Nullable String field) {
    }

    /** What a warning says about the reading itself. */
    public enum WarningCode {
        /** The model was not sure of the value. */
        LOW_CONFIDENCE,
        /** The value could not be read as what the field holds (a date, an amount, a tax id). */
        UNREADABLE_VALUE,
        /** The file is not the kind of document that was asked for. */
        NOT_EXPECTED_DOCUMENT
    }
}
