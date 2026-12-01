package com.ebim.tms.shared.reference;

/**
 * Seals and opens a credential the server must be able to <em>use</em> - not merely check - with the
 * one deployment key TMS already holds for that purpose (V35, {@code tms.integration.webhooks.secret-key},
 * {@code TMS_WEBHOOK_SECRET_KEY}).
 *
 * <p>Implemented by {@code integration}'s {@code WebhookSecretVault}, which owns the key and the
 * AES-256-GCM scheme ({@code WebhookSecretCipher}). It is a port so that a second module needing a
 * recoverable secret - the GPS vendor connections of V85 hold a Geotab login, a Wialon token and a
 * per-connection webhook signing secret - reuses that one key and that one cipher instead of growing
 * a second key setting and a second place where secrets can be decrypted.
 *
 * <p>The rule {@code WebhookSecretVault} states applies to every caller: an opened value is used and
 * dropped - never logged, stored or put in a view.
 */
public interface CredentialSealPort {

    /** Whether the deployment has a key. Without one nothing can be sealed and callers refuse. */
    boolean configured();

    /**
     * @throws com.ebim.tms.shared.api.FeatureNotConfiguredException when there is no key (a 503
     *     naming the missing capability, not a startup failure)
     */
    String seal(String plaintext);

    /**
     * @throws IllegalStateException when the ciphertext does not authenticate (wrong key or an
     *     edited row)
     */
    String open(String ciphertext);
}
