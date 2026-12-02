package com.ebim.tms.planning.domain;

/**
 * An execution action a carrier user takes from the portal (V70, ADR-018 addendum). Mirrors
 * {@code ck_portal_action_receipt_action}: it names what an {@code Idempotency-Key} was spent on, so
 * the same key cannot be replayed onto a different action.
 */
public enum PortalAction {
    STOP_ARRIVE,
    STOP_START_SERVICE,
    STOP_COMPLETE,
    STOP_FAIL,
    DELIVERY_RECORD,
    INCIDENT_REPORT,
    /** A payment taken at the door for an order of the stop (V93, ADR-041). */
    COD_COLLECT,
    /** The driver started the trip - «Iniciar viaje» (V96, ADR-044). Names the trip only. */
    TRIP_START,
    /** The driver reordered (or proposed an order for) their pending stops (V97, ADR-045). Names the trip only. */
    STOP_REORDER,
    /** A payment taken at a stop for a collection task - a debt without a delivery (V98, ADR-046). */
    COD_TASK_COLLECT
}
