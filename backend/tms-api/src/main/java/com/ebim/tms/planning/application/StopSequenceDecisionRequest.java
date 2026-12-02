package com.ebim.tms.planning.application;

import jakarta.validation.constraints.Size;

/**
 * The office's decision on a driver's stop order proposal (ADR-045).
 *
 * @param version the trip version the office saw; optional on approval (when given, a stale one is a 409)
 * @param reason  why it was rejected; required to reject, at most 500 characters
 */
public record StopSequenceDecisionRequest(Long version,
        @Size(max = 500, message = "must be at most 500 characters") String reason) {
}
