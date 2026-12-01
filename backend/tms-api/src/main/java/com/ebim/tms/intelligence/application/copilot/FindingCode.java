package com.ebim.tms.intelligence.application.copilot;

/**
 * What the copilot can find. Each code is one deterministic rule in {@link CopilotRules}; the
 * frontend owns its title and default next action (i18n), the model may add a sentence about why
 * it matters right now.
 *
 * <p>{@code meaning} is the plain description the prompt gives the model, so it never has to guess
 * what a code means.
 */
public enum FindingCode {
    STOPS_PAST_WINDOW("Stops still not served whose service window has already closed."),
    DELAY_RISK("Stops not yet served that are predicted to arrive after their service window closes. Kind "
            + "PREDICTED_HISTORY: a statistical model learned from this company's own past stops gives the "
            + "probability (metric, %) and the factors that raise it; PREDICTED_RULE: too little history, so a rule "
            + "on the planned arrival estimate decided it; STOP_ETA_MISSES_WINDOW: the planned arrival estimate "
            + "already falls outside the window. Nobody is late yet - it is a prediction, not a fact."),
    TRIPS_OVERDUE("Trips that should have departed already and have not."),
    TRIPS_DEPARTED_LATE("Trips that departed after their planned departure time."),
    OPEN_EXCEPTIONS("Open trip incidents (breakdown, customer closed, delivery rejected, ...)."),
    DISPATCH_BLOCKED("Trips that cannot be dispatched: no carrier vehicle, or vehicle/driver unavailable."),
    AWAITING_DISPATCH_CONFIRMATION("Trips waiting for the warehouse's dispatch, or warehouse dispatches that do "
            + "not match the plan."),
    ORDER_HOLD_ON_COMMITTED_TRIP("An order on hold is loaded on a trip that is already committed."),
    SETTLEMENT_DISCREPANCIES("Carrier invoices that differ from the expected freight cost and await a decision."),
    FLEET_DOCUMENTS_EXPIRED("Vehicle or driver compliance documents already expired."),
    FLEET_DOCUMENTS_EXPIRING("Vehicle or driver compliance documents expiring soon."),
    UNPLANNED_ORDERS("Orders released for planning and not yet on any trip."),
    DRAFT_TRIPS("Trips still in draft for the day: planned but not confirmed.");

    private final String meaning;

    FindingCode(String meaning) {
        this.meaning = meaning;
    }

    public String meaning() {
        return meaning;
    }
}
