package com.ebim.tms.intelligence.application.delayrisk;

import com.ebim.tms.intelligence.application.delayrisk.DelayRiskPredictor.Factor;
import java.util.Locale;

/**
 * A factor as one plain-English line for the narrating model (ADR-035 minimisation): what the
 * feature is and the number behind it, never whose - "the trip's carrier", "this zone", not their
 * names. The screen says the same thing in Spanish with the names, from the structured factor.
 */
public final class DelayRiskFactorText {

    private DelayRiskFactorText() {
    }

    public static String forModel(Factor factor) {
        String body = switch (factor.code()) {
            case CARRIER -> "stops run by the trip's carrier" + rate(factor);
            case CARRIER_ZONE -> "the trip's carrier in this zone" + rate(factor);
            case DESTINATION -> "this destination" + rate(factor);
            case ROUTE -> "this route" + rate(factor);
            case VEHICLE_TYPE -> "this vehicle type" + rate(factor);
            case WEEKDAY -> "trips on this weekday" + rate(factor);
            case HOUR_BUCKET -> "windows closing at this time of day" + rate(factor);
            case PLAN_SLACK -> slack(factor) + rate(factor);
            case RUNNING_DELAY -> (factor.minutes() == null ? "the trip runs behind plan"
                    : "the trip runs " + factor.minutes() + " min behind plan") + rate(factor);
            case OPEN_INCIDENTS -> "the trip has an open incident" + rate(factor);
            case LEG_SLOWNESS -> (factor.ratio() == null ? "legs into this destination run slower than planned"
                    : "legs into this destination have run " + percentSlower(factor.ratio())
                            + "% slower than planned") + rate(factor);
        };
        return factor.code().name() + ": " + body;
    }

    private static String slack(Factor factor) {
        Long minutes = factor.minutes();
        if (minutes == null) {
            return "no stamped arrival estimate";
        }
        return minutes < 0 ? "projected arrival " + (-minutes) + " min after the window closes"
                : "only " + minutes + " min of margin before the window closes";
    }

    private static String rate(Factor factor) {
        if (factor.lateRate() == null || factor.sampleSize() == null) {
            return "";
        }
        return String.format(Locale.ROOT, " (late in %d%% of %d past stops)", Math.round(factor.lateRate() * 100),
                factor.sampleSize());
    }

    static long percentSlower(double ratio) {
        return Math.round((ratio - 1) * 100);
    }
}
