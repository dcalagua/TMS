package com.ebim.tms.shared.settings;

import java.util.Locale;

/**
 * May the driver reorder the pending stops of a trip on the road (migration V97, ADR-045)? A per-company
 * setting, {@code company_settings.driver_stop_reorder}.
 *
 * <p>Whatever the mode, only {@code PENDING} stops move, only while the trip is {@code IN_TRANSIT}, and the
 * order is written through the office's own en-route path (ADR-037) with {@code sequence_source = DRIVER}.
 */
public enum DriverStopReorderMode {
    /** The driver's order is applied at once. The default. */
    FREE,
    /** The driver proposes; the office approves (and it is applied) or rejects with a reason. */
    APPROVAL,
    /** The driver follows the office's order. */
    DISABLED;

    /** Lenient read of the stored value: anything unknown is the default, never an error on a read path. */
    public static DriverStopReorderMode of(String value) {
        if (value == null) {
            return FREE;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return FREE;
        }
    }
}
