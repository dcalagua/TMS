package com.ebim.tms.shared.reference;

import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Where the inbound API hands a collection task the ERP sends (V98, ADR-046,
 * {@code POST /integration/v1/collection-tasks}): a debt the driver collects at a stop without a delivery,
 * such as an earlier invoice. Implemented by {@code planning}, which owns the tasks and their rules.
 * Upserted by the sender's {@code externalSource} + {@code externalReference}; TMS records and moves no
 * money (D-01). Opens its own transaction, like the other intake ports, so a refusal leaves nothing behind.
 */
public interface CollectionTaskIntakePort {

    /**
     * One task as the ERP sends it.
     *
     * @param destinationCode the customer's location code in TMS (an active location)
     * @param acceptedMethods method codes; absent means CASH, TRANSFER, YAPE_PLIN and CHECK
     * @param collectFrom the first operating day to collect it; absent means today in the company's zone
     * @param cancelled true withdraws the task (refused once something was collected)
     */
    record Command(UUID integrationClientId, String externalSource, String externalReference, String destinationCode,
            String customerName, String documentType, String documentNumber, String currency, BigDecimal amount,
            List<String> acceptedMethods, LocalDate dueDate, LocalDate collectFrom, String notes, boolean cancelled,
            String cancelReason) {
    }

    enum Outcome { CREATED, UPDATED, UNCHANGED }

    /** @param status OPEN, PARTIAL, COLLECTED or CANCELLED */
    record Result(UUID id, Outcome outcome, String status, UUID tripId) {
    }

    Result upsert(CompanyScope scope, Command command);
}
