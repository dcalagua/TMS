package com.ebim.tms.integration.application;

import java.util.UUID;

/**
 * The answer to a collection task upsert (V98, ADR-046).
 *
 * @param outcome CREATED (201), UPDATED or UNCHANGED (200)
 * @param status  OPEN, PARTIAL, COLLECTED or CANCELLED
 * @param tripId  the trip that collects it, when one stops at the customer; null otherwise
 */
public record CollectionTaskResultV1(UUID id, String outcome, String status, UUID tripId) {
}
