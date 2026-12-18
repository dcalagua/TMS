package com.ebim.tms.tracking.application;

import com.ebim.tms.shared.api.FeatureNotConfiguredException;
import com.ebim.tms.shared.reference.CredentialSealPort;
import com.ebim.tms.tracking.application.port.GpsProviderClient.Account;
import com.ebim.tms.tracking.domain.GpsProviderConnection;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Seals and opens a GPS connection's credential document (V85) through {@link CredentialSealPort} -
 * the V35 key and cipher, so TMS still has exactly one key that can decrypt a stored secret.
 *
 * <p>The document is a flat JSON object: {@code {"database","userName","password"}} for Geotab,
 * {@code {"token"}} for Wialon, {@code {"secret"}} for the generic webhook. An opened document goes
 * straight into an {@link Account} (whose {@code toString} omits it) and is never logged or returned.
 */
@Component
public class GpsCredentials {

    private final CredentialSealPort seal;
    private final ObjectMapper json;

    public GpsCredentials(CredentialSealPort seal, ObjectMapper json) {
        this.seal = seal;
        this.json = json;
    }

    /** Refuses with a 503 that names the missing setting, before anything is written. */
    public void requireConfigured() {
        if (!seal.configured()) {
            throw new FeatureNotConfiguredException("GPS provider connections need the deployment's credential "
                    + "key (TMS_WEBHOOK_SECRET_KEY, tms.integration.webhooks.secret-key) to store vendor "
                    + "credentials encrypted. An administrator must set it first.");
        }
    }

    public String seal(Map<String, String> secrets) {
        requireConfigured();
        return seal.seal(json.writeValueAsString(secrets));
    }

    public Map<String, String> open(GpsProviderConnection connection) {
        if (!connection.hasCredential()) {
            return Map.of();
        }
        String document = seal.open(connection.credentialCiphertext());
        Map<String, String> secrets = new LinkedHashMap<>();
        try {
            JsonNode node = json.readTree(document);
            node.properties().forEach(entry -> secrets.put(entry.getKey(), entry.getValue().asString()));
        } catch (JacksonException corrupt) {
            throw new IllegalStateException("the stored GPS credential is not a JSON document");
        }
        return secrets;
    }

    public Account account(GpsProviderConnection connection) {
        return new Account(connection.id(), connection.companyId(), connection.endpointUrl(), open(connection));
    }
}
