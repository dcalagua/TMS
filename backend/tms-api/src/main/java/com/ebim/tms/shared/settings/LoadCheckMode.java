package com.ebim.tms.shared.settings;

import java.util.Locale;

/**
 * Whether the carrier portal asks the driver to confirm the load before the first stop (migration
 * V82, ADR-018 addendum "driver app parity"). A per-company setting.
 *
 * <p>The check is a check, not a dispatch: in no mode does it move a trip or an order (ADR-009,
 * ADR-013). {@link #REQUIRED} only refuses the <em>portal's</em> stop actions until the check exists;
 * the office is never blocked by it.
 */
public enum LoadCheckMode {
    /** Not offered in the portal. */
    OFF,
    /** Offered, never required. The default. */
    OPTIONAL,
    /** The portal refuses a stop action of the trip until the driver has confirmed the load. */
    REQUIRED;

    /** Lenient read of the stored value: anything unknown is the default, never an error on a read path. */
    public static LoadCheckMode of(String value) {
        if (value == null) {
            return OPTIONAL;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return OPTIONAL;
        }
    }
}
