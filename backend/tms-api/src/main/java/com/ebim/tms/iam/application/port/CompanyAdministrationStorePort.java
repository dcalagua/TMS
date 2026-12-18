package com.ebim.tms.iam.application.port;

import com.ebim.tms.iam.domain.CompanyProfileRow;
import com.ebim.tms.shared.settings.CompanySettings;
import java.util.Optional;
import java.util.UUID;

/**
 * The statements behind company administration: the profile, the settings row and creating a company.
 * Implemented by {@code CompanyAdministrationRepository} in {@code infrastructure}; the method names are its own.
 */
public interface CompanyAdministrationStorePort {

    Optional<CompanyProfileRow> findProfile(UUID companyId);

    int updateCompany(UUID companyId, String name, String taxIdentifier, String timeZone, UUID actorId);

    /** Insert-or-update in one statement: the settings row may or may not exist (V34 section 4). */
    void saveSettings(UUID companyId, CompanySettings settings, UUID actorId);

    boolean companyCodeTaken(UUID organizationId, String code);

    UUID insertCompany(UUID organizationId, String code, String name, String taxIdentifier, String timeZone,
            UUID actorId);

    /**
     * Whether the caller holds an active organization-wide membership in this organization - a {@code membership}
     * row with {@code company_id IS NULL}: the authority creating a company needs, since a new company has no
     * membership and therefore no scope to check yet.
     */
    boolean hasOrganizationWideMembership(UUID appUserId, UUID organizationId);
}
