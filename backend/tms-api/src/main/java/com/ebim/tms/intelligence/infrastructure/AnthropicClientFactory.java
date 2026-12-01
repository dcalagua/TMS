package com.ebim.tms.intelligence.infrastructure;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.ebim.tms.intelligence.application.AiProperties;
import org.springframework.stereotype.Component;

/**
 * Builds the SDK client from {@code tms.ai.*}. A seam of its own so the adapter is tested against a
 * mocked client and never the network.
 */
@Component
public class AnthropicClientFactory {

    /** @return the client, or {@code null} when no API key is configured */
    public AnthropicClient create(AiProperties properties) {
        if (!properties.anthropic().configured()) {
            return null;
        }
        return AnthropicOkHttpClient.builder()
                .apiKey(properties.anthropic().apiKey())
                .timeout(properties.requestTimeout())
                // One retry for a transient 429/5xx; more would hold a request thread for minutes.
                .maxRetries(1)
                .build();
    }
}
