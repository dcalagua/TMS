package com.ebim.tms.shared.notification;

import com.ebim.tms.shared.settings.TrackingPlateDisplay;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * How much of a fact a final customer may be told, wherever they are told it: on the public tracking
 * page (ADR-029 T5) and in a message (ADR-032). One rule in one place - the page and the WhatsApp text
 * must never disagree about the plate or the window. {@code orders.domain.PublicDisclosure} delegates
 * here.
 */
public final class CustomerDisclosure {

    /** Characters of a plate left readable when it is masked. */
    public static final int PLATE_VISIBLE = 3;

    /** The character that replaces a hidden one. */
    public static final char MASK = '•';

    /** Width of the arrival window drawn around a point estimate (ADR-011 gives a point). */
    public static final Duration ESTIMATE_WINDOW = Duration.ofHours(1);

    private CustomerDisclosure() {
    }

    /**
     * An amount as a customer reads it (ADR-041): {@code S/ 1,234.50} for soles, {@code US$ 20.00} for
     * dollars, the ISO code before any other currency. Two decimals, never converted.
     */
    public static String money(String currency, java.math.BigDecimal amount) {
        if (amount == null) {
            return null;
        }
        String symbol = currency == null ? "" : switch (currency) {
            case "PEN" -> "S/";
            case "USD" -> "US$";
            default -> currency;
        };
        String figure = String.format(java.util.Locale.US, "%,.2f",
                amount.setScale(2, java.math.RoundingMode.HALF_UP));
        return symbol.isEmpty() ? figure : symbol + " " + figure;
    }

    /** The arrival window a customer is shown. */
    public record Window(OffsetDateTime from, OffsetDateTime to, String basis) {
        public static final String ESTIMATE = "ESTIMATE";
        public static final String SERVICE_WINDOW = "SERVICE_WINDOW";
    }

    /**
     * The plate as the company chose to publish it. {@code MASKED} keeps the last three letters or
     * digits and the separators ({@code ABC-123} becomes {@code •••-123}); a plate with three or fewer
     * of them is masked whole. {@code HIDDEN} publishes nothing.
     */
    public static String plate(String licensePlate, TrackingPlateDisplay display) {
        if (licensePlate == null || licensePlate.isBlank() || display != TrackingPlateDisplay.MASKED) {
            return null;
        }
        String plate = licensePlate.trim();
        long significant = plate.chars().filter(Character::isLetterOrDigit).count();
        long keepFrom = significant <= PLATE_VISIBLE ? Long.MAX_VALUE : significant - PLATE_VISIBLE;
        StringBuilder out = new StringBuilder(plate.length());
        long seen = 0;
        for (char c : plate.toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                out.append(seen >= keepFrom ? c : MASK);
                seen++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * The window around an estimated arrival: one hour, starting half an hour before the estimate and
     * rounded down to the quarter. Without an estimate, the stop's own service window on its planning
     * day, in the company's zone. Without either, null - never an invented time.
     */
    public static Window arrivalWindow(OffsetDateTime estimate, LocalDate planningDate, LocalTime windowStart,
            LocalTime windowEnd, ZoneId zone) {
        if (estimate != null) {
            OffsetDateTime centred = estimate.minus(ESTIMATE_WINDOW.dividedBy(2));
            OffsetDateTime from = centred.truncatedTo(ChronoUnit.HOURS)
                    .plusMinutes((centred.getMinute() / 15) * 15L);
            return new Window(from, from.plus(ESTIMATE_WINDOW), Window.ESTIMATE);
        }
        if (planningDate != null && windowStart != null && windowEnd != null && windowEnd.isAfter(windowStart)) {
            return new Window(planningDate.atTime(windowStart).atZone(zone).toOffsetDateTime(),
                    planningDate.atTime(windowEnd).atZone(zone).toOffsetDateTime(), Window.SERVICE_WINDOW);
        }
        return null;
    }
}
