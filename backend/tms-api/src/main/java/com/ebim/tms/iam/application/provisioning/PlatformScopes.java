package com.ebim.tms.iam.application.provisioning;

/**
 * The operations MasterAdmin may perform on TMS, as {@code scope} values and as the Spring
 * authorities they become: tenant creation and status, commercial entitlements, and the operational
 * lifecycle (suspend / reactivate).
 *
 * <p>Named {@code <product>:<resource>:<verb>} like every other product of the suite
 * ({@code ewm:tenant:create}, {@code esupplier:tenant:create}); {@code tms} is the product code
 * MasterAdmin registers TMS under.
 *
 * <p>Plain constants of the TMS contract, so the application ({@code PlatformInventoryProperties}) and
 * the security chain read the same values. Reading them out of a token is the chain's job:
 * {@code api.security.PlatformProvisioningAuthentication} (ADR-048 section 9).
 */
public final class PlatformScopes {

    public static final String TENANT_CREATE = "tms:tenant:create";
    public static final String TENANT_READ = "tms:tenant:read";
    /** Commercial entitlements (V56). Separate from tenant creation: neither implies the other. */
    public static final String ENTITLEMENTS_WRITE = "tms:entitlements:write";
    public static final String ENTITLEMENTS_READ = "tms:entitlements:read";
    /**
     * Operational lifecycle (lifecycle.v1, V58, ADR-021). Separate from both of the above: a provisioning
     * or entitlements credential suspends nobody, and a lifecycle credential creates and sells nothing.
     */
    public static final String LIFECYCLE_WRITE = "tms:lifecycle:write";
    public static final String LIFECYCLE_READ = "tms:lifecycle:read";

    public static final String AUTHORITY_PREFIX = "SCOPE_";
    public static final String AUTHORITY_TENANT_CREATE = AUTHORITY_PREFIX + TENANT_CREATE;
    public static final String AUTHORITY_TENANT_READ = AUTHORITY_PREFIX + TENANT_READ;
    public static final String AUTHORITY_ENTITLEMENTS_WRITE = AUTHORITY_PREFIX + ENTITLEMENTS_WRITE;
    public static final String AUTHORITY_ENTITLEMENTS_READ = AUTHORITY_PREFIX + ENTITLEMENTS_READ;
    public static final String AUTHORITY_LIFECYCLE_WRITE = AUTHORITY_PREFIX + LIFECYCLE_WRITE;
    public static final String AUTHORITY_LIFECYCLE_READ = AUTHORITY_PREFIX + LIFECYCLE_READ;

    private PlatformScopes() {}
}
