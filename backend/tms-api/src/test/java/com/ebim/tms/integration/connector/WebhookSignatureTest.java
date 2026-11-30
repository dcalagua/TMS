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
}
