package com.ebim.tms.tracking.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import org.jspecify.annotations.Nullable;

/**
 * The one response that carries a secret: a generic-webhook connection's signing secret, on creation
 * and on rotation (V85). It is not stored in clear and is never shown again; the screen says so.
 * {@code webhookSecret} is null for polled vendors, whose credential was typed by the caller.
 */
@DeclaredNullability
public record GpsConnectionSecretView(GpsConnectionView connection, @Nullable String webhookSecret,
        @Nullable String notice) {

    static GpsConnectionSecretView of(GpsConnectionView connection, String webhookSecret) {
        return new GpsConnectionSecretView(connection, webhookSecret, webhookSecret == null ? null
                : "This signing secret is shown once. Give it to the GPS vendor now: TMS keeps it encrypted "
                        + "and cannot show it again - rotating issues a new one.");
    }

    @Override
    public String toString() {
        return "GpsConnectionSecretView[connection=" + connection.id() + "]";
    }
}
