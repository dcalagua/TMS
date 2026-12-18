package com.ebim.tms.iam.application.provisioning;

/**
 * Who called the provisioning surface, as far as the verified token says.
 *
 * <p>{@code subject} and {@code jti} were validated. {@code actorId} and {@code actorRole} are
 * copied from the signed token <b>for the audit trail only</b>: MasterAdmin authorized its operator
 * before signing, and TMS must not take a second decision with a different rule set. Nothing in TMS
 * reads them to decide anything; authorization is the scope, and only the scope.
 *
 * <p>Each value is already bounded when it gets here: {@code api.security.PlatformProvisioningAuthentication}
 * reads the claims and trims them.
 */
public record PlatformCaller(String subject, String jti, String actorId, String actorRole) {
}
