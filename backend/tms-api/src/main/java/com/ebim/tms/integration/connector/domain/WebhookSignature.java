package com.ebim.tms.integration.connector.domain;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The signature both shops put on a webhook: {@code base64(HMAC-SHA256(secret, raw body))}.
 *
 * <p>Shopify sends it in {@code X-Shopify-Hmac-Sha256} (the key is the app's client secret),
 * WooCommerce in {@code X-WC-Webhook-Signature} (the key is the secret typed on the webhook) and Jumpseller
 * in {@code Jumpseller-Hmac-Sha256} (the key is the store's hooks token). Tiendanube signs the same HMAC but
 * hex-encodes it ({@link #verifiesHexOrBase64}). The
 * computation is the same, and it is over the <b>exact bytes received</b>: a body that was parsed and
 * re-serialised - reordered keys, a different number format, a trailing newline - no longer verifies,
 * which is why the receiving controller takes the body as {@code byte[]}.
 *
 * <p>The comparison is {@link MessageDigest#isEqual}, constant time in the length of the expected
 * value, on the decoded bytes: a timing difference would let a caller learn the right signature one
 * byte at a time.
 */
public final class WebhookSignature {

    private static final String ALGORITHM = "HmacSHA256";

    private WebhookSignature() {
    }

    /** {@code base64(HMAC-SHA256(secret, body))}, the value a sender puts in the header. */
    public static String sign(byte[] body, String secret) {
        return Base64.getEncoder().encodeToString(hmac(body, secret));
    }

    /**
     * @param header the header value as received; null, blank or not base64 is simply "does not verify"
     * @return whether the header is the signature of {@code body} under {@code secret}
     */
    public static boolean verifies(byte[] body, String secret, String header) {
        if (body == null || secret == null || secret.isEmpty() || header == null || header.isBlank()) {
            return false;
        }
        byte[] presented;
        try {
            presented = Base64.getDecoder().decode(header.strip());
        } catch (IllegalArgumentException notBase64) {
            return false;
        }
        return MessageDigest.isEqual(hmac(body, secret), presented);
    }

    /** {@code hex(HMAC-SHA256(secret, body))}, lower case: what Tiendanube puts in {@code x-linkedstore-hmac-sha256}. */
    public static String signHex(byte[] body, String secret) {
        return HexFormat.of().formatHex(hmac(body, secret));
    }

    /**
     * Tiendanube / Nuvemshop (V92): their documentation computes the header with PHP's
     * {@code hash_hmac('sha256', $body, $appSecret)}, i.e. lower-case hex. A header that is 64 hex characters
     * is read as hex (either case); anything else is tried as base64, so a proxy or an SDK that re-encodes it
     * still verifies. Both are the same MAC over the same bytes, compared in constant time.
     */
    public static boolean verifiesHexOrBase64(byte[] body, String secret, String header) {
        if (body == null || secret == null || secret.isEmpty() || header == null || header.isBlank()) {
            return false;
        }
        String value = header.strip();
        if (value.length() == 64 && value.chars().allMatch(c -> Character.digit(c, 16) >= 0)) {
            return MessageDigest.isEqual(hmac(body, secret), HexFormat.of().parseHex(value.toLowerCase(java.util.Locale.ROOT)));
        }
        return verifies(body, secret, value);
    }

    private static byte[] hmac(byte[] body, String secret) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return mac.doFinal(body);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("HMAC-SHA256 is not available", impossible);
        }
    }
}
