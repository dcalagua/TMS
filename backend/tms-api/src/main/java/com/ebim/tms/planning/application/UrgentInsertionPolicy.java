package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.TripStatus;

/**
 * Which of today's trips an urgent order may join, and on what condition (ADR-037 section 3).
 *
 * <p>TMS orders have no type: every order is goods leaving its origin for its destination, so the
 * goods are on a vehicle only if they were loaded at the origin. That is the whole rule:
 *
 * <ul>
 *   <li>{@code DRAFT} - the plan is a sketch: the order joins like any assignment.</li>
 *   <li>{@code CONFIRMED} - the plan is committed but nothing is loaded yet: the order joins, capacity
 *       is checked against the frozen snapshot, and the warehouse is told
 *       ({@code TRANSPORT_PLAN_UPDATED}, {@code change=ORDER_ADDED}). Amends ADR-013 section 9.</li>
 *   <li>{@code READY_FOR_DISPATCH} - loaded and documented: refused ({@link #TRUCK_LOADED}). Adding
 *       goods now means reopening a closed load at the dock, which the warehouse contract does not
 *       have; wait for departure with the goods on board, or cancel and replan.</li>
 *   <li>{@code IN_TRANSIT} - the vehicle left the origin, so the order's goods are on it only if
 *       somebody put them there. Allowed only when the office states it
 *       ({@code goodsOnBoard}: spare stock carried, a load moved from another truck), never assumed
 *       ({@link #GOODS_NOT_ON_BOARD}). Pickup or collection orders do not exist in the model and are
 *       not invented here.</li>
 *   <li>{@code COMPLETED}, {@code CANCELLED} - nothing joins a finished trip ({@link #TRIP_CLOSED}).</li>
 * </ul>
 */
final class UrgentInsertionPolicy {

    static final String TRUCK_LOADED = "TRUCK_LOADED";
    static final String GOODS_NOT_ON_BOARD = "GOODS_NOT_ON_BOARD";
    static final String TRIP_CLOSED = "TRIP_CLOSED";

    private UrgentInsertionPolicy() {
    }

    /** The states whose trips are listed as candidates at all. */
    static boolean isCandidate(TripStatus status) {
        return status == TripStatus.DRAFT || status == TripStatus.CONFIRMED
                || status == TripStatus.READY_FOR_DISPATCH || status == TripStatus.IN_TRANSIT;
    }

    /** True when joining the trip needs the office's statement that the goods are already on the vehicle. */
    static boolean requiresGoodsOnBoard(TripStatus status) {
        return status == TripStatus.IN_TRANSIT;
    }

    /** Why the trip cannot take the order whatever its figures, or null when it can. */
    static String refusal(TripStatus status, boolean goodsOnBoard) {
        return switch (status) {
            case DRAFT, CONFIRMED -> null;
            case READY_FOR_DISPATCH -> TRUCK_LOADED;
            case IN_TRANSIT -> goodsOnBoard ? null : GOODS_NOT_ON_BOARD;
            case COMPLETED, CANCELLED -> TRIP_CLOSED;
        };
    }
}
