package com.ebim.tms.intelligence.application.documents;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One deterministic comparison between what the document says and what TMS knows or what the
 * country's rules allow. Decided by Java, never by the model. The screen words it by {@code code}.
 *
 * @param field the extracted field it is about ({@code issuerTaxId}, {@code vehiclePlate}...), or
 *     {@code lines[2]} for an invoice line
 * @param documentValue what the document says (normalised)
 * @param tmsValue what TMS has, or the expected shape; {@code null} when there is nothing to show
 * @param referenceId the TMS record the check found (the carrier with that RUC, the trip with that
 *     shipment number, the registered document), so the form can use it; {@code null} otherwise
 */
@DeclaredNullability
public record CrossCheck(String code, Status status, String field, @Nullable String documentValue,
        @Nullable String tmsValue, @Nullable UUID referenceId) {

    public enum Status {
        /** The document agrees with TMS or with the rule. */
        MATCH,
        /** The document says one thing and TMS another. */
        MISMATCH,
        /** The value cannot be what it claims to be (check digit, format, arithmetic). */
        INVALID,
        /** TMS has no record to compare with (no carrier with that RUC, no such shipment). */
        NOT_FOUND,
        /** Worth knowing; neither right nor wrong. */
        INFO
    }

    static CrossCheck of(String code, Status status, String field, String documentValue, String tmsValue) {
        return new CrossCheck(code, status, field, documentValue, tmsValue, null);
    }

    public boolean isProblem() {
        return status == Status.MISMATCH || status == Status.INVALID;
    }
}
