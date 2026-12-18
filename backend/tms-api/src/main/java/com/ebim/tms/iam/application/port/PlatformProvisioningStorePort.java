package com.ebim.tms.iam.application.port;

import com.ebim.tms.iam.domain.provisioning.ProvisioningAuditEntry;
import com.ebim.tms.iam.domain.provisioning.ProvisioningMetadata;
import com.ebim.tms.iam.domain.provisioning.ProvisioningRecord;
import java.util.Optional;
import java.util.UUID;

/**
 * Every statement the MasterAdmin provisioning surface runs (ADR-012, V51). Implemented by
 * {@code PlatformProvisioningRepository} in {@code infrastructure}, on the backend's owning connection: the
 * caller is a MasterAdmin machine, never a company-scoped one, and the identity tables and the V51 tables are not
 * writable by {@code tms_app}.
 *
 * <p>There is deliberately no statement here that writes {@code app_user.auth_user_id} or touches the Supabase
 * {@code auth} schema: provisioning never activates a login.
 */
public interface PlatformProvisioningStorePort {

    /**
     * Serializes concurrent calls for the same key or the same MasterAdmin tenant until the end of the
     * transaction.
     */
    void lock(String lockName);

    /**
     * Not a tenant read and cannot be one: an idempotency key belongs to the control plane, and the row it finds
     * decides whether a tenant gets created - there is no company to name yet.
     */
    Optional<ProvisioningRecord> findByIdempotencyKey(String idempotencyKey);

    Optional<ProvisioningRecord> findByControlPlaneTenantId(UUID controlPlaneTenantId);

    boolean organizationCodeTaken(String code);

    Optional<ExistingProfile> findProfileByEmail(String email);

    UUID insertOrganization(String code, String name);

    UUID insertCompany(UUID organizationId, String code, String name, String taxIdentifier, String timeZone);

    void insertCompanySettings(UUID companyId, String defaultCountry);

    /** A profile with {@code auth_user_id} NULL: the person cannot sign in until an operator links it. */
    UUID insertPreprovisionedProfile(String email, String fullName);

    UUID insertOrganizationWideMembership(UUID appUserId, UUID organizationId);

    /** @return the rows inserted: zero means the role catalogue is broken, and the caller treats it as a failure */
    int grantRole(UUID membershipId, String roleCode);

    UUID insertProvisioning(NewProvisioning row, ProvisioningMetadata metadata);

    void recordAudit(ProvisioningAuditEntry entry);

    /** An existing {@code tms.app_user} with the requested email. */
    record ExistingProfile(UUID id, boolean active) {}

    /** The functional columns of a new {@code platform_provisioning_request} row. */
    record NewProvisioning(
            UUID controlPlaneTenantId,
            String requestHash,
            UUID organizationId,
            UUID companyId,
            UUID adminAppUserId,
            UUID adminMembershipId,
            boolean adminProfileReused,
            String productCode,
            String contractVersion,
            String tenantCode,
            String environment,
            String tenantType,
            String deploymentMode,
            String planCode) {}
}
