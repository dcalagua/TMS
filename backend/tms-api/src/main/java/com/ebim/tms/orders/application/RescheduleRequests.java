package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.RescheduleReason;
import com.ebim.tms.shared.api.InvalidRequestException;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The request bodies of «Reprogramar» and «Reeditar» (V95, ADR-043), and the one place their reason and
 * note are read.
 */
public final class RescheduleRequests {

    static final int MAX_NOTE = 500;

    private RescheduleRequests() {
    }

    /** {@code POST /orders/{id}/reschedule}. */
    public record RescheduleRequest(
            @NotNull(message = "is required") LocalDate serviceDate,
            @NotNull(message = "is required") String reasonCode,
            @Size(max = MAX_NOTE, message = "must be at most 500 characters") String note) {
    }

    /** {@code POST /orders/reschedule}: one date and one reason for every order; each its own transaction. */
    public record BulkRescheduleRequest(
            @NotEmpty(message = "must name at least one order") @Size(max = 200, message = "must be at most 200")
            List<@NotNull UUID> orderIds,
            @NotNull(message = "is required") LocalDate serviceDate,
            @NotNull(message = "is required") String reasonCode,
            @Size(max = MAX_NOTE, message = "must be at most 500 characters") String note) {

        RescheduleRequest single() {
            return new RescheduleRequest(serviceDate, reasonCode, note);
        }
    }

    /** {@code POST /orders/{id}/redelivery}; {@code originId} null keeps the original's origin. */
    public record RedeliveryRequest(
            @NotNull(message = "is required") LocalDate serviceDate,
            @NotNull(message = "is required") String reasonCode,
            @Size(max = MAX_NOTE, message = "must be at most 500 characters") String note,
            UUID originId) {
    }

    /** A reason and its note, checked: a known code, at most 500 characters, and a note for OTHER. */
    record Reason(RescheduleReason code, String note) {
    }

    static Reason reason(String reasonCode, String note) {
        if (reasonCode == null || reasonCode.isBlank()) {
            throw new InvalidRequestException("reasonCode is required: one of " + Arrays.toString(RescheduleReason.values())
                    + ".");
        }
        RescheduleReason code;
        try {
            code = RescheduleReason.valueOf(reasonCode.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("reasonCode must be one of " + Arrays.toString(RescheduleReason.values())
                    + "; was '" + reasonCode + "'.");
        }
        String trimmed = note == null || note.isBlank() ? null : note.trim();
        if (trimmed != null && trimmed.length() > MAX_NOTE) {
            throw new InvalidRequestException("note must be at most 500 characters.");
        }
        if (code.requiresNote() && trimmed == null) {
            throw new InvalidRequestException("note is required when the reason is OTHER: say what happened.");
        }
        return new Reason(code, trimmed);
    }

    /** The new date is today or later, in the company's zone. */
    static void requireNotPast(LocalDate serviceDate, LocalDate today) {
        if (serviceDate == null) {
            throw new InvalidRequestException("serviceDate is required.");
        }
        if (serviceDate.isBefore(today)) {
            throw new InvalidRequestException("serviceDate " + serviceDate + " is in the past: the earliest is today ("
                    + today + ").");
        }
    }
}
