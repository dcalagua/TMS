package com.ebim.tms.intelligence.domain.delayrisk;

/** How a probability of arriving late is shown: three bands, cut by {@code DelayRiskProperties}. */
public enum RiskBand {
    LOW,
    MEDIUM,
    HIGH;

    public static RiskBand of(double probability, double mediumFrom, double highFrom) {
        if (probability >= highFrom) {
            return HIGH;
        }
        return probability >= mediumFrom ? MEDIUM : LOW;
    }
}
