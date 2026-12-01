package com.ebim.tms.integration.connector;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.integration.connector.domain.WebhookSignature;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The HMAC both shops put on a webhook (ADR-038): {@code base64(HMAC-SHA256(secret, raw body))}. The
 * expected value below is the one Shopify's and WooCommerce's documentation compute for this body and key
 * ({@code echo -n '{"id":1}' | openssl dgst -sha256 -hmac 'shpss_test_secret' -binary | base64}).
 */
class WebhookSignatureTest {

    private static final String SECRET = "shpss_test_secret";
    private static final byte[] BODY = "{\"id\":1}".getBytes(StandardCharsets.UTF_8);

    @Test
    @DisplayName("the signature of the exact bytes under the secret verifies")
    void validSignatureVerifies() {
        String header = WebhookSignature.sign(BODY, SECRET);
        assertThat(header).isEqualTo("K2XDCjoIIQnsCAW9wJNjHt4VwaiFCMoHAkXVA+JPSq0=");
        assertThat(WebhookSignature.verifies(BODY, SECRET, header)).isTrue();
        assertThat(WebhookSignature.verifies(BODY, SECRET, "  " + header + " ")).as("surrounding whitespace").isTrue();
    }

    @Test
    @DisplayName("another secret, a changed body, a re-serialised body or garbage does not verify")
    void invalidSignaturesAreRefused() {
        String header = WebhookSignature.sign(BODY, SECRET);
        assertThat(WebhookSignature.verifies(BODY, "another_secret", header)).isFalse();
        assertThat(WebhookSignature.verifies("{\"id\":2}".getBytes(StandardCharsets.UTF_8), SECRET, header)).isFalse();
        // The same JSON, re-serialised with a space: the signature covers bytes, not meaning.
        assertThat(WebhookSignature.verifies("{\"id\": 1}".getBytes(StandardCharsets.UTF_8), SECRET, header)).isFalse();
        assertThat(WebhookSignature.verifies(BODY, SECRET, "not base64 !!")).isFalse();
        assertThat(WebhookSignature.verifies(BODY, SECRET, "")).isFalse();
        assertThat(WebhookSignature.verifies(BODY, SECRET, null)).isFalse();
        assertThat(WebhookSignature.verifies(BODY, "", header)).isFalse();
        assertThat(WebhookSignature.verifies(null, SECRET, header)).isFalse();
    }

    @Test
    @DisplayName("Jumpseller (V92): Jumpseller-Hmac-Sha256 is the same base64 HMAC, under the store's hooks token")
    void jumpsellerSignature() throws Exception {
        byte[] body = fixture("jumpseller-order.json");
        String hooksToken = "jumpseller-hooks-token-0123456789";
        String header = WebhookSignature.sign(body, hooksToken);

        assertThat(WebhookSignature.verifies(body, hooksToken, header)).isTrue();
        assertThat(WebhookSignature.verifies(body, "another-hooks-token", header)).isFalse();
        byte[] tampered = new String(body, StandardCharsets.UTF_8).replace("\"qty\": 3", "\"qty\": 30")
                .getBytes(StandardCharsets.UTF_8);
        assertThat(WebhookSignature.verifies(tampered, hooksToken, header)).isFalse();
    }

    @Test
    @DisplayName("Tiendanube (V92): x-linkedstore-hmac-sha256 is hex (PHP hash_hmac); either case, or base64, verifies")
    void tiendanubeSignature() {
        byte[] body = "{\"store_id\":4567890,\"event\":\"order/created\",\"id\":1032457891}".getBytes(StandardCharsets.UTF_8);
        String appSecret = "tiendanube-app-secret-abcdef";
        String hex = WebhookSignature.signHex(body, appSecret);

        // echo -n '{"id":1}' | openssl dgst -sha256 -hmac 'shpss_test_secret': the hex of the base64 value above
        assertThat(WebhookSignature.signHex(BODY, SECRET))
                .isEqualTo("2b65c30a3a082109ec0805bdc093631ede15c1a88508ca070245d503e24f4aad");
        assertThat(hex).matches("[0-9a-f]{64}");
        assertThat(WebhookSignature.verifiesHexOrBase64(body, appSecret, hex)).isTrue();
        assertThat(WebhookSignature.verifiesHexOrBase64(body, appSecret, hex.toUpperCase())).isTrue();
        assertThat(WebhookSignature.verifiesHexOrBase64(body, appSecret, WebhookSignature.sign(body, appSecret))).isTrue();

        assertThat(WebhookSignature.verifiesHexOrBase64(body, "another-app-secret", hex)).isFalse();
        assertThat(WebhookSignature.verifiesHexOrBase64("{\"store_id\":1}".getBytes(StandardCharsets.UTF_8), appSecret,
                hex)).isFalse();
        assertThat(WebhookSignature.verifiesHexOrBase64(body, appSecret, "zz" + hex.substring(2))).isFalse();
        assertThat(WebhookSignature.verifiesHexOrBase64(body, appSecret, null)).isFalse();
        assertThat(WebhookSignature.verifiesHexOrBase64(body, appSecret, "")).isFalse();
    }

    private static byte[] fixture(String name) throws java.io.IOException {
        try (java.io.InputStream in = WebhookSignatureTest.class.getResourceAsStream("/connectors/" + name)) {
            return in.readAllBytes();
        }
    }
}
