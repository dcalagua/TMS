package com.ebim.tms.intelligence.application.copilot;

/** How urgent a finding is. Decided by {@link CopilotRules}, never by the model. */
public enum FindingSeverity {
    /** Something is going wrong now and a customer will notice: act in minutes. */
    CRITICAL(4),
    /** Will become critical this shift if nobody acts. */
    HIGH(3),
    /** Needs an owner today. */
    MEDIUM(2),
    /** Worth knowing; can wait. */
    LOW(1);

    private final int weight;

    FindingSeverity(int weight) {
        this.weight = weight;
    }

    public int weight() {
        return weight;
    }
}
