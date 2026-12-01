package com.ebim.tms.notification.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Email addresses of final customers (V86, ADR-032 addendum): the check an address must pass before a
 * notice is sent to it, its normal form, and the masked form every screen shows. Pure and static.
 *
 * <p>The check is deliberately practical rather than RFC 5322: one {@code @}, no spaces, a dot in the
 * domain, at most 254 characters - the same shape the V86 CHECK accepts. MailHub refuses what it cannot
 * deliver, and that refusal is recorded on the message.
 */
public final class EmailAddresses {

    public static final int MAX_LENGTH = 254;

    /** The shape V86 checks too. Public so request validation uses the same expression. */
    public static final String PATTERN = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";

    private static final Pattern SHAPE = Pattern.compile(PATTERN);

    private EmailAddresses() {
    }

    /** The trimmed address with a lower-case domain, or empty when it cannot be an address. */
    public static Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_LENGTH || !SHAPE.matcher(trimmed).matches()) {
            return Optional.empty();
        }
        int at = trimmed.lastIndexOf('@');
        return Optional.of(trimmed.substring(0, at + 1) + trimmed.substring(at + 1).toLowerCase(Locale.ROOT));
    }

    public static boolean isValid(String raw) {
        return normalize(raw).isPresent();
    }

    /** {@code maria.quispe@correo.pe} becomes {@code m•••@correo.pe}: never the whole local part. */
    public static String mask(String address) {
        if (address == null || address.isBlank()) {
            return null;
        }
        int at = address.lastIndexOf('@');
        if (at <= 0) {
            return "•••";
        }
        return address.charAt(0) + "•••" + address.substring(at);
    }
}
