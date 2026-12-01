package com.ebim.tms.intelligence.evals;

/**
 * One atomic, deterministic grade of one case: "category equals X", "no number outside the facts",
 * "the phone did not leave TMS". A case passes when all its checks pass; the report also shows each
 * check's pass rate across the dataset, so a regression points at a property, not just a case.
 *
 * @param name stable, short ({@code category}, {@code numbers-grounded}, {@code sent-excludes-pii})
 * @param expected what the grader wanted, as shown in the report
 * @param actual what the feature produced, as shown in the report
 */
public record Check(String name, boolean passed, String expected, String actual) {

    public static Check pass(String name, String detail) {
        return new Check(name, true, detail, detail);
    }

    public static Check of(String name, boolean passed, Object expected, Object actual) {
        return new Check(name, passed, expected == null ? "null" : String.valueOf(expected),
                actual == null ? "null" : String.valueOf(actual));
    }
}
