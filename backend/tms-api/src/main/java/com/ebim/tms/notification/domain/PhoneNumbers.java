package com.ebim.tms.notification.domain;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Turns the free-text phones the office types (V75: {@code "+593 4 2690-100 ext. 12"}) into the
 * international form a messaging provider needs, and masks them for every screen (V80, ADR-032).
 *
 * <p>Deliberately small: strip the extension and the punctuation, honour a leading {@code +} or
 * {@code 00}, and otherwise prefix the company's country code, dropping one national trunk zero
 * ({@code 09...} in Ecuador). A result outside 8-15 digits is refused rather than guessed at - a message
 * to the wrong person is worse than no message.
 */
public final class PhoneNumbers {

    /** Calling codes of the countries the product is sold in, plus the neighbours a fleet crosses into. */
    private static final Map<String, String> CALLING_CODES = Map.ofEntries(
            Map.entry("PE", "51"), Map.entry("EC", "593"), Map.entry("CO", "57"), Map.entry("CL", "56"),
            Map.entry("BO", "591"), Map.entry("AR", "54"), Map.entry("BR", "55"), Map.entry("MX", "52"),
            Map.entry("US", "1"), Map.entry("PA", "507"), Map.entry("CR", "506"), Map.entry("GT", "502"),
            Map.entry("PY", "595"), Map.entry("UY", "598"), Map.entry("VE", "58"), Map.entry("DO", "1"),
            Map.entry("ES", "34"));

    private PhoneNumbers() {
    }

    /**
     * The phone as {@code +<digits>} (E.164), or empty when it cannot be one.
     *
     * @param defaultCountry ISO 3166 alpha-2 of the company ({@code company_settings.default_country}),
     *     used when the number carries no international prefix
     */
    public static Optional<String> toE164(String raw, String defaultCountry) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String text = raw.trim().toLowerCase(Locale.ROOT);
        // An extension is for a person dialling, not for a message.
        int extension = indexOfExtension(text);
        if (extension >= 0) {
            text = text.substring(0, extension);
        }
        boolean international = text.startsWith("+");
        String digits = text.replaceAll("[^0-9]", "");
        if (!international && digits.startsWith("00")) {
            international = true;
            digits = digits.substring(2);
        }
        if (!international) {
            String code = CALLING_CODES.get(defaultCountry == null ? "" : defaultCountry.toUpperCase(Locale.ROOT));
            if (code == null) {
                return Optional.empty();
            }
            if (digits.startsWith(code) && digits.length() > code.length() + 7) {
                // Typed with the country code but without the plus: "51 987 654 321".
                international = true;
            } else {
                if (digits.startsWith("0")) {
                    digits = digits.substring(1);
                }
                digits = code + digits;
            }
        }
        if (digits.length() < 8 || digits.length() > 15 || digits.startsWith("0")) {
            return Optional.empty();
        }
        return Optional.of("+" + digits);
    }

    /**
     * How a screen shows a number: the country code and the last three digits, {@code +51 •••••••321}.
     * Enough for the office to recognise "the one ending in 321", not enough to copy.
     */
    public static String mask(String e164) {
        if (e164 == null || e164.isBlank()) {
            return null;
        }
        String digits = e164.replaceAll("[^0-9]", "");
        if (digits.length() <= 5) {
            return "•".repeat(digits.length());
        }
        int codeLength = digits.length() > 11 ? 3 : 2;
        String code = digits.substring(0, codeLength);
        String tail = digits.substring(digits.length() - 3);
        return "+" + code + " " + "•".repeat(digits.length() - codeLength - 3) + tail;
    }

    private static int indexOfExtension(String text) {
        for (String marker : new String[] {"ext", "anexo", "x", "#"}) {
            int index = text.indexOf(marker);
            if (index > 0) {
                return index;
            }
        }
        return -1;
    }
}
