package com.ebim.tms.intelligence.application.documents;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Optional;

/**
 * The SRI (Ecuador) clave de acceso: 49 digits that restate the document's own identity, ending in
 * a modulo-11 check digit. Pure and local: what it can tell is that a key was mistyped or misread,
 * or that it belongs to another document - never that the SRI authorised it (TMS does not ask).
 *
 * <pre>
 *  1-8   issue date ddMMyyyy      24     environment (1 test, 2 production)
 *  9-10  document code (06 guía)  25-30  establishment + emission point
 * 11-23  issuer RUC               31-39  sequential
 *                                 40-47  numeric code, 48 emission type, 49 check digit
 * </pre>
 */
public record SriAccessKey(String key, LocalDate issueDate, String documentCode, String issuerRuc,
        String environment, String establishment, String emissionPoint, String sequential) {

    public static final int LENGTH = 49;

    /** The parts of a 49-digit key, or empty when it is not 49 digits. The date may be null if invalid. */
    public static Optional<SriAccessKey> parse(String key) {
        if (key == null || !key.matches("^\\d{49}$")) {
            return Optional.empty();
        }
        LocalDate date;
        try {
            date = LocalDate.of(Integer.parseInt(key.substring(4, 8)), Integer.parseInt(key.substring(2, 4)),
                    Integer.parseInt(key.substring(0, 2)));
        } catch (DateTimeException invalid) {
            date = null;
        }
        return Optional.of(new SriAccessKey(key, date, key.substring(8, 10), key.substring(10, 23),
                key.substring(23, 24), key.substring(24, 27), key.substring(27, 30), key.substring(30, 39)));
    }

    /** Modulo 11 over the first 48 digits, weights 2..7 from the right; 11 -> 0, 10 -> 1. */
    public static int checkDigit(String first48) {
        int sum = 0;
        int weight = 2;
        for (int index = first48.length() - 1; index >= 0; index--) {
            sum += (first48.charAt(index) - '0') * weight;
            weight = weight == 7 ? 2 : weight + 1;
        }
        int digit = 11 - (sum % 11);
        if (digit == 11) {
            return 0;
        }
        return digit == 10 ? 1 : digit;
    }

    public boolean checkDigitValid() {
        return checkDigit(key.substring(0, 48)) == key.charAt(48) - '0';
    }

    /** establecimiento-puntoEmision-secuencial, the way the SRI prints the document number. */
    public String documentNumber() {
        return establishment + "-" + emissionPoint + "-" + sequential;
    }
}
