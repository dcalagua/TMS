package com.ebim.tms.tracking.domain;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The signature a GPS vendor puts on each push to its connection's URL (V85,
 * {@code docs/integrations/GPS_PROVIDERS_V1.md}).
 *
 * <p>Deliberately the scheme of TMS's own outbound webhooks ({@code WebhookSecrets}, V35), seen from
 * the other side: header {@code X-TMS-Signature: t=<unix seconds>,v1=<hex>}, where the hex is
 * HMAC-SHA-256 over {@code "<t>.<raw body>"} keyed with the connection's secret. An integrator who has
 * verified a Stripe, GitHub or TMS webhook already knows how to produce it, and binding the timestamp
 * into the MAC is what lets TMS refuse a replay older than the tolerance.
 */
public final class GpsWebhookSignature {

    public static final String HEADER = "X-TMS-Signature";
    public static final String SECRET_PREFIX = "tmsg_";

    private static final String HMAC = "HmacSHA256";
    private static final SecureRandom RANDOM = new SecureRandom();

    private GpsWebhookSignature() {
    }

    /** {@code tmsg_} + base64url of 32 random bytes. */
    public static String newSecret() {
        byte[] material = new byte[32];
        RANDOM.nextBytes(material);
        return SECRET_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(material);
    }

    /** The last four characters - all any screen shows of a secret. */
    public static String hint(String secret) {
        return secret.substring(secret.length() - 4);
    }

    public static String header(String secret, long epochSeconds, byte[] body) {
        return "t=" + epochSeconds + ",v1=" + sign(secret, epochSeconds, body);
    }

    public static String sign(String secret, long epochSeconds, byte[] body) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC));
            mac.update((epochSeconds + ".").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("HMAC-SHA-256 is not available", impossible);
        }
    }

    /**
     * Whether {@code header} is a valid signature of {@code body} made within {@code toleranceSeconds}
     * of {@code nowEpochSeconds}. Constant-time on the MAC; any malformed header is simply false.
     */
    public static boolean verify(String secret, String header, byte[] body, long nowEpochSeconds,
            long toleranceSeconds) {
        if (header == null) {
            return false;
        }
        OptionalLong timestamp = OptionalLong.empty();
        String presented = null;
        for (String part : header.split(",")) {
            String trimmed = part.trim();
            if (trimmed.startsWith("t=")) {
                try {
                    timestamp = OptionalLong.of(Long.parseLong(trimmed.substring(2)));
                } catch (NumberFormatException malformed) {
                    return false;
                }
            } else if (trimmed.startsWith("v1=")) {
                presented = trimmed.substring(3);
            }
        }
        if (timestamp.isEmpty() || presented == null
                || Math.abs(nowEpochSeconds - timestamp.getAsLong()) > toleranceSeconds) {
            return false;
        }
        byte[] expected = sign(secret, timestamp.getAsLong(), body).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, presented.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }
}
