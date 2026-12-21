package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;

/**
 * What the intake did with a batch of phone positions (ADR-033 section 3).
 *
 * @param recorded stored as new points
 * @param skipped  accepted and not stored: a replay of a point already stored (the offline queue
 *                 resending), one inside the sampling interval, one older than the newest, or a
 *                 fix too imprecise to draw. Never an error - a phone must not retry these
 * @param refused  rejected as invalid (a clock far in the future, a point older than the intake
 *                 accepts). Also not retried: the next fix replaces it
 */
@DeclaredNullability
public record PortalPositionResult(int recorded, int skipped, int refused) {
}
