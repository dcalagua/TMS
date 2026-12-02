package com.ebim.tms.shared.settings;

import java.util.Locale;

/**
 * What follows a failed or partial delivery, per company (migration V95, ADR-043).
 *
 * <p>Both modes allow «Reeditar» - a new linked order {@code <root>-R<n>} with what is still owed. The
 * difference is whether the older «Reabrir» (ADR-009: the same order back to the pool) stays allowed.
 */
public enum RedeliveryMode {
    /** «Reabrir» puts the same order back in the pool, as before V95. The default. */
    REOPEN,
    /** «Reabrir» is refused: a second attempt is always a new order with its own number. */
    REDELIVERY_ORDER;

    /** Lenient read of the stored value: anything unknown is the default, never an error on a read path. */
    public static RedeliveryMode of(String value) {
        if (value == null) {
            return REOPEN;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return REOPEN;
        }
    }
}
