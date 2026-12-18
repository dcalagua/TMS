package com.ebim.tms.iam.api.security;

import com.ebim.tms.iam.application.provisioning.PlatformCaller;
import com.ebim.tms.iam.application.provisioning.PlatformScopes;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * An authenticated MasterAdmin call.
 *
 * <p>Deliberately NOT a {@code CompanyScopedAuthentication}: provisioning creates the company, so
 * it cannot already be scoped to one. That is also what keeps {@code TenantScopedDataSource} from
 * switching the connection to {@code tms_app} for this path - the identity tables and the V51 tables
 * are written by the owning connection, exactly as {@code PrincipalResolutionService} reads them.
 *
 * <p>Authorities are the token's scopes as {@code SCOPE_<scope>} and nothing else. {@code actor_role}
 * never becomes an authority: if it did, TMS's access policy would be written by another system's
 * role catalogue.
 */
public final class PlatformProvisioningAuthentication extends AbstractAuthenticationToken {

    /** Longest value copied from a claim into a log or audit column. */
    static final int MAX_CLAIM_LENGTH = 200;

    private final PlatformCaller caller;

    private PlatformProvisioningAuthentication(PlatformCaller caller, Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.caller = caller;
        setAuthenticated(true);
    }

    /** Converts a token that already passed every validator of {@link PlatformM2mJwtDecoders}. */
    public static PlatformProvisioningAuthentication from(Jwt token) {
        PlatformCaller caller = new PlatformCaller(
                bounded(token.getSubject()),
                bounded(token.getId()),
                bounded(token.getClaim("actor_id")),
                bounded(token.getClaim("actor_role")));
        return new PlatformProvisioningAuthentication(caller, scopesOf(token).stream()
                .map(scope -> new SimpleGrantedAuthority(PlatformScopes.AUTHORITY_PREFIX + scope))
                .toList());
    }

    /**
     * The scopes a token carries, whether the issuer wrote them as a space-separated string
     * (RFC 8693) or as a JSON array. Any other shape - a number, an object - is read as NO scopes,
     * never as all of them.
     */
    static List<String> scopesOf(Jwt token) {
        Object claim = token.getClaim("scope");
        return switch (claim) {
            case String text -> Stream.of(text.split("\\s+"))
                    .map(String::trim)
                    .filter(scope -> !scope.isEmpty())
                    .toList();
            case Collection<?> values -> values.stream()
                    .filter(Objects::nonNull)
                    .map(String::valueOf)
                    .map(String::trim)
                    .filter(scope -> !scope.isEmpty())
                    .toList();
            case null, default -> List.of();
        };
    }

    static String bounded(Object claim) {
        if (!(claim instanceof String text) || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.length() > MAX_CLAIM_LENGTH ? trimmed.substring(0, MAX_CLAIM_LENGTH) : trimmed;
    }

    @Override
    public Object getCredentials() {
        // The token is not kept: nothing downstream needs it, and a credential that is not held
        // cannot be logged by accident.
        return null;
    }

    @Override
    public PlatformCaller getPrincipal() {
        return caller;
    }

    @Override
    public String getName() {
        return caller.subject();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PlatformProvisioningAuthentication that
                && super.equals(that) && caller.equals(that.caller);
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + caller.hashCode();
    }
}
