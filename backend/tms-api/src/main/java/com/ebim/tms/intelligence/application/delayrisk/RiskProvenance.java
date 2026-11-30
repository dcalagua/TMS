package com.ebim.tms.intelligence.application.delayrisk;

/**
 * Where a predicted probability came from (ADR-036).
 *
 * <ul>
 *   <li>{@code HISTORY} - the company's fitted model, with at least {@code minSamples} served stops
 *       behind it;</li>
 *   <li>{@code RULE} - no usable history (never fitted, too few stops, an outdated model): the
 *       deterministic rule on the stamped ETA, the running delay and open incidents. Honest about
 *       knowing less, never silent.</li>
 * </ul>
 */
public enum RiskProvenance {
    HISTORY,
    RULE
}
