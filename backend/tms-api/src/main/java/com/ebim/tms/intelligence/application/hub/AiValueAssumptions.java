package com.ebim.tms.intelligence.application.hub;

import com.ebim.tms.shared.api.InvalidRequestException;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The company's assumptions behind «Valor generado» (V92, ADR-035 addendum "AI hub"). Stored as JSON
 * on {@code company_settings.ai_value_assumptions}; a missing object or field means the default
 * below. Every figure derived from one of these is shown on screen as an assumption, beside the
 * measured figure it multiplies.
 *
 * @param costPerKm variable cost of one kilometre in {@code currency}; null = derive it from the own-fleet
 *     cost profiles (fuel + maintenance + depreciation per km), and without them show km only
 * @param currency what {@code costPerKm} and {@code hourlyLaborCost} are in, ISO 4217
 * @param planningMinutesPerOptimizedTrip planner minutes an applied optimiser proposal saves on one trip
 * @param minutesPerDocumentRead minutes of typing one document the AI read saves
 * @param minutesPerOrderIntake minutes of typing one AI order reading (a pasted email, a sheet) saves
 * @param hourlyLaborCost cost of an office hour in {@code currency}; null = show hours only
 * @param fallbackEmissionFactorKgPerKm kg CO2e per km for trips whose vehicle type has no factor (V73);
 *     null = those km are left out of the CO2 figure and counted as such
 * @param aiCostPerMillionTokens what a million model tokens cost the company; null = no cost estimate
 * @param aiCostCurrency what {@code aiCostPerMillionTokens} is in
 */
public record AiValueAssumptions(
        BigDecimal costPerKm,
        String currency,
        Integer planningMinutesPerOptimizedTrip,
        Integer minutesPerDocumentRead,
        Integer minutesPerOrderIntake,
        BigDecimal hourlyLaborCost,
        BigDecimal fallbackEmissionFactorKgPerKm,
        BigDecimal aiCostPerMillionTokens,
        String aiCostCurrency) {

    public static final String DEFAULT_CURRENCY = "PEN";
    public static final int DEFAULT_PLANNING_MINUTES = 10;
    public static final int DEFAULT_DOCUMENT_MINUTES = 5;
    public static final int DEFAULT_INTAKE_MINUTES = 4;
    public static final String DEFAULT_AI_COST_CURRENCY = "USD";

    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    private static final BigDecimal MAX_MONEY = new BigDecimal("1000000");
    private static final BigDecimal MAX_FACTOR = new BigDecimal("50");
    private static final int MAX_MINUTES = 480;

    /** Fills every missing field with its default; never validates (a stored object was validated on write). */
    public AiValueAssumptions {
        currency = normaliseCurrency(currency, DEFAULT_CURRENCY);
        planningMinutesPerOptimizedTrip = planningMinutesPerOptimizedTrip == null ? DEFAULT_PLANNING_MINUTES
                : planningMinutesPerOptimizedTrip;
        minutesPerDocumentRead = minutesPerDocumentRead == null ? DEFAULT_DOCUMENT_MINUTES : minutesPerDocumentRead;
        minutesPerOrderIntake = minutesPerOrderIntake == null ? DEFAULT_INTAKE_MINUTES : minutesPerOrderIntake;
        aiCostCurrency = normaliseCurrency(aiCostCurrency, DEFAULT_AI_COST_CURRENCY);
    }

    public static AiValueAssumptions defaults() {
        return new AiValueAssumptions(null, null, null, null, null, null, null, null, null);
    }

    /**
     * Refuses what an administrator cannot have meant: negative or absurd money, a factor over the V73
     * ceiling, minutes beyond a working day, a malformed currency.
     */
    public AiValueAssumptions validated() {
        money("costPerKm", costPerKm);
        money("hourlyLaborCost", hourlyLaborCost);
        money("aiCostPerMillionTokens", aiCostPerMillionTokens);
        if (fallbackEmissionFactorKgPerKm != null && (fallbackEmissionFactorKgPerKm.signum() <= 0
                || fallbackEmissionFactorKgPerKm.compareTo(MAX_FACTOR) > 0)) {
            throw new InvalidRequestException("fallbackEmissionFactorKgPerKm must be greater than 0 and at most 50.");
        }
        minutes("planningMinutesPerOptimizedTrip", planningMinutesPerOptimizedTrip);
        minutes("minutesPerDocumentRead", minutesPerDocumentRead);
        minutes("minutesPerOrderIntake", minutesPerOrderIntake);
        return this;
    }

    private static void money(String field, BigDecimal value) {
        if (value != null && (value.signum() < 0 || value.compareTo(MAX_MONEY) > 0)) {
            throw new InvalidRequestException(field + " must be between 0 and 1000000.");
        }
    }

    private static void minutes(String field, Integer value) {
        if (value != null && (value < 0 || value > MAX_MINUTES)) {
            throw new InvalidRequestException(field + " must be between 0 and " + MAX_MINUTES + " minutes.");
        }
    }

    private static String normaliseCurrency(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String upper = value.strip().toUpperCase(Locale.ROOT);
        if (!CURRENCY.matcher(upper).matches()) {
            throw new InvalidRequestException("A currency is a three-letter ISO 4217 code.");
        }
        return upper;
    }
}
