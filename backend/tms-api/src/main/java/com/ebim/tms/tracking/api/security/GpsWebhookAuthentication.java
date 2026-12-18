package com.ebim.tms.tracking.api.security;

import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.MachineAuthentication;
import com.ebim.tms.tracking.application.GpsWebhookService;
import java.io.Serial;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * A GPS vendor push whose signature checked out (V85). Company-scoped, so
 * {@code TenantScopedDataSource} binds RLS to the connection's company and the tenant suspension filter
 * sees the write; machine-attributed ({@code gps-webhook:<connection>}); and holding exactly one
 * authority, {@link #AUTHORITY}, which nothing else in TMS grants - the webhook handler requires it.
 */
public final class GpsWebhookAuthentication extends AbstractAuthenticationToken implements MachineAuthentication {

    public static final String AUTHORITY = "gps.webhook:push";

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient GpsWebhookService.Caller caller;

    public GpsWebhookAuthentication(GpsWebhookService.Caller caller) {
        super(List.of(new SimpleGrantedAuthority(AUTHORITY)));
        this.caller = caller;
        setAuthenticated(true);
    }

    @Override
    public GpsWebhookService.Caller getPrincipal() {
        return caller;
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public String getName() {
        return machineActorLabel();
    }

    @Override
    public Optional<CompanyScope> companyScope() {
        return Optional.of(caller.scope());
    }

    @Override
    public String machineActorLabel() {
        return "gps-webhook:" + caller.connectionId();
    }
}
