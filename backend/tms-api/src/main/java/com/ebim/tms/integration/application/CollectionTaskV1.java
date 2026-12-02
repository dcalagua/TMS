package com.ebim.tms.integration.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * One debt the driver collects at a stop without a delivery ({@code POST /integration/v1/collection-tasks},
 * {@code INBOUND_API_V1.md} section 16, ADR-046): an earlier invoice, a receipt, a debit note. Upserted by
 * {@code externalSource} + {@code externalReference}. TMS records the payment; it moves no money (D-01).
 *
 * @param destinationCode the customer's location code in TMS (an active location)
 * @param documentType    INVOICE, RECEIPT, DEBIT_NOTE or OTHER
 * @param acceptedMethods CASH, TRANSFER, YAPE_PLIN, CHECK; absent means all four
 * @param collectFrom     the first operating day a trip may collect it; absent means today
 * @param cancelled       true withdraws the task (refused once something was collected); the other fields
 *                        are then ignored
 */
public record CollectionTaskV1(
        @NotBlank @Size(max = 60) String externalSource,
        @NotBlank @Size(max = 120) String externalReference,
        @Size(max = 64) String destinationCode,
        @Size(max = 200) String customerName,
        @Size(max = 20) String documentType,
        @Size(max = 60) String documentNumber,
        @Pattern(regexp = "^[A-Za-z]{3}$") String currency,
        @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
        @Size(max = 4) List<String> acceptedMethods,
        LocalDate dueDate,
        LocalDate collectFrom,
        @Size(max = 500) String notes,
        Boolean cancelled,
        @Size(max = 500) String cancelReason) {
}
