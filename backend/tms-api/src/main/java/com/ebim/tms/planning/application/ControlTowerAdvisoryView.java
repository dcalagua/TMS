package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Something worth knowing about a shipment that <b>does not stop it</b> (JOB 23, Control Tower V3).
 *
 * <h2>Why this is not on the blockers panel</h2>
 *
 * A {@link ControlTowerBlockerView} is a state that makes {@code dispatch} refuse: the truck is not
 * going anywhere until somebody fixes it. An advisory is a fact a supervisor should know and may
 * reasonably do nothing about today. Putting the two in one list is how a panel stops being read -
 * once a screen has cried wolf about a rounding difference, the shipment that genuinely cannot
 * depart is one row among forty.
 *
 * <p>JOB 12 kept the blockers panel to hard stops for exactly this reason and named the alternative
 * as not-built. V3 adds the advisories <b>beside</b> it rather than into it.
 *
 * <h2>Nothing here owns any state</h2>
 *
 * Every advisory is read from the module that owns the fact and is never copied. A settlement
 * discrepancy is resolved on the settlement screen; this row links to it and offers no way to close
 * it. Two records of one dispute would drift apart the first time somebody resolved the wrong one.
 *
 * @param type      what kind of thing this is - the UI groups on it and each has a different fix
 * @param tripId    the shipment it concerns, always present: an advisory about nothing in
 *                  particular belongs on a dashboard, not on a day's control tower
 * @param sourceId  the id of the record in its owning module, so the UI can link straight to it
 * @param amount    the money involved where there is any, or <b>null</b> - never zero standing in
 *                  for "the two sides could not be compared" (V46's rule, carried through)
 * @param detail    the sentence, composed by whoever owns the fact rather than assembled here
 */
@DeclaredNullability
public record ControlTowerAdvisoryView(
        AdvisoryType type,
        @Nullable UUID tripId,
        @Nullable String shipmentNumber,
        @Nullable UUID sourceId,
        @Nullable BigDecimal amount,
        @Nullable String currency,
        String detail) {

    /**
     * The kinds of advisory V3 raises.
     *
     * <p>Two, not a catalogue. Each has a real source and a real fix; an advisory nobody can act on
     * is noise wearing a severity, and the fastest way to make this panel worthless is to fill it
     * with things that are merely true.
     */
    public enum AdvisoryType {

        /**
         * A carrier's invoice disagrees with what we expected this shipment to cost (V46).
         *
         * <p>Advisory and not a blocker on purpose: the truck ran, the goods arrived, and the money
         * question is settled afterwards by somebody else. Resolved in Settlement, never here.
         */
        SETTLEMENT_DISCREPANCY_OPEN,

        /**
         * The arrival estimate for a stop falls outside its service window (V43,
         * {@code eta_misses_window}).
         *
         * <p>An estimate, and the panel says so. It is not the same fact as a stop that <em>has</em>
         * run late, which is what {@code outstandingStops} reports - one is a prediction somebody
         * can still act on and the other is history. Keeping them apart is the difference between
         * "leave earlier" and "call the customer".
         */
        STOP_ETA_MISSES_WINDOW,

        /** The current warehouse dispatch document of a shipment disagrees with the plan, or was not applied (V53). */
        DISPATCH_MISMATCH,

        /** EXTERNAL_REQUIRED: past its planned departure, and no warehouse dispatch has arrived (V53). */
        AWAITING_WAREHOUSE_DISPATCH,

        /** A warehouse dispatch document names a shipment this company does not have (V53). */
        EXTERNAL_DISPATCH_UNMATCHED,

        /**
         * An order on this shipment was put on a blocking hold after it was planned (ADR-014 section
         * 7, migration V54). {@code sourceId} is the order.
         *
         * <p>The hold unplans nothing - that would be a silent change to a shipment somebody may
         * already be loading. Until the trip leaves it is also a dispatch blocker
         * ({@code DispatchReadiness.BlockerCode.ORDER_HOLD_ON_COMMITTED_TRIP}); the way out is to lift
         * the hold, or to cancel and replan the trip.
         */
        ORDER_HOLD_ON_COMMITTED_TRIP
    }
}
