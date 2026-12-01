package com.ebim.tms.intelligence.application.settlement;

/**
 * What the explainer suggests a person does with a discrepancy. A suggestion only: the settlement
 * screen's own buttons, under {@code settlement.invoice:match} / {@code :approve}, are what act.
 */
public enum DiscrepancyRecommendation {
    /** Accept the difference: it favours the company, or it is explained and fair. */
    APPROVE,
    /** Reject the difference / the invoice as presented (duplicate, wrong currency, unjustified). */
    REJECT,
    /** The carrier over-billed: ask for a credit note for the excess. */
    REQUEST_CREDIT_NOTE,
    /** The facts do not decide it: look at the trip, the tariff or the documents first. */
    INVESTIGATE
}
