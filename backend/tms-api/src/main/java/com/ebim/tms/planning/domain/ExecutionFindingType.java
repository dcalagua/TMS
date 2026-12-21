package com.ebim.tms.planning.domain;

/** What an execution review can find in how a trip ran (ADR-047, V99). Informative: none moves a lifecycle. */
public enum ExecutionFindingType {
    /** Stationary somewhere that is neither the origin nor one of the trip's stops. */
    LONG_STOP,
    /** Moving, but at walking speed, away from its places: congestion, probably. */
    SLOW_MOVEMENT,
    /** Served for longer than the stop's planned service time plus the tolerance. */
    CUSTOMER_WAIT,
    /** Left the origin later than planned. */
    DEPOT_DELAY,
    /** Reached before a stop planned ahead of it. */
    OUT_OF_SEQUENCE,
    /** The GPS was at the stop and nobody pressed «Llegué». */
    ARRIVAL_NOT_MARKED,
    /** «Llegué» was pressed far from the customer's stored location. */
    LOCATION_MISMATCH
}
