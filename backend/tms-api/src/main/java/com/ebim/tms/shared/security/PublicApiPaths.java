package com.ebim.tms.shared.security;

import com.ebim.tms.shared.config.TmsApiProperties;
import org.springframework.stereotype.Component;

/**
 * Resolves the small set of URLs that are intentionally reachable without authentication,
 * keeping the configured API base path in one place instead of hard-coding {@code /api/v1} in
 * the security chain.
 *
 * <p>The list is short by design and every entry is justified. Adding one is a security
 * decision, not a routing convenience.
 */
@Component
public class PublicApiPaths {

    private final TmsApiProperties properties;

    public PublicApiPaths(TmsApiProperties properties) {
        this.properties = properties;
    }

    /**
     * Liveness/identification endpoint used by the frontend before sign-in, so an operator can
     * tell "the backend is down" from "my token is rejected". Returns no tenant or user data.
     */
    public String systemInfo() {
        return properties.basePath() + "/system/info";
    }

    /**
     * Everything under the anonymous area, which {@code PublicTrackingSecurityConfig} claims as a chain
     * of its own (ADR-029 T7). Only {@link #trackingLink()} is served inside it; the rest is denied, so
     * an endpoint added under this prefix without a line in that chain is refused, not published.
     */
    public String publicArea() {
        return properties.basePath() + "/public/**";
    }

    /**
     * A customer tracking link (ADR-029): {@code GET} only, one path segment - the token - and a
     * minimal projection of one order. The token is the credential; there is no other.
     */
    public String trackingLink() {
        return properties.basePath() + "/public/tracking/*";
    }

    /**
     * The delivery survey of a tracking link (V80, ADR-029 addendum): {@code POST} only, the token and the
     * literal {@code survey}. The one write of the anonymous area - a rating of the link's own order, once.
     */
    public String trackingSurvey() {
        return properties.basePath() + "/public/tracking/*/survey";
    }

    /**
     * The «Constancia de entrega» of a tracking link (V93, ADR-041, ADR-029 addendum 3): {@code GET} only,
     * the token and the literal {@code proof-of-delivery}. A PDF of what the page already shows, plus the
     * photos, the signature and what was collected; every refusal is the page's 404.
     */
    public String trackingProofOfDelivery() {
        return properties.basePath() + "/public/tracking/*/proof-of-delivery";
    }

    /**
     * The tracking widget lookup (V86, ADR-029 addendum 2): {@code POST} only, the literal {@code widget}, a
     * public widget key and the literal {@code lookup}. An order number and the consignee's last four phone
     * digits for a short-lived tracking link; every refusal is the same 404.
     */
    public String trackingWidgetLookup() {
        return properties.basePath() + "/public/tracking/widget/*/lookup";
    }

    /**
     * «¿Olvidaste tu contraseña?» (ADR-031): anonymous because the person cannot sign in. It reveals
     * nothing - the answer is the same for every address - and it is rate limited.
     */
    public String passwordReset() {
        return properties.basePath() + "/auth/password-reset";
    }

    /** @see TmsApiProperties#publicDocumentation() */
    public boolean documentationIsPublic() {
        return properties.publicDocumentation();
    }
}
