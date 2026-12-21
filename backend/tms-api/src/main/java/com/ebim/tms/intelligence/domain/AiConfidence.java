package com.ebim.tms.intelligence.domain;

/**
 * How sure a model said it was of a value it read or chose. A model's own word, never a measurement: the screen shows
 * it beside the value so a person knows where to look first. An answer outside the three reads as {@code LOW}.
 */
public enum AiConfidence {
    HIGH,
    MEDIUM,
    LOW
}
