package com.ebim.tms.integration.connector.domain;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The signature both shops put on a webhook: {@code base64(HMAC-SHA256(secret, raw body))}.
 *
 * <p>Shopify sends it in {@code X-Shopify-Hmac-Sha256} (the key is the app's client secret) and
 * WooCommerce in {@code X-WC-Webhook-Signature} (the key is the secret typed on the webhook). The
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
