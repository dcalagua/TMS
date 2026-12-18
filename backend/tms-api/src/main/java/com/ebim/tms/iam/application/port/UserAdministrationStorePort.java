package com.ebim.tms.iam.application.port;

import com.ebim.tms.iam.domain.AdministeredUserRow;
import com.ebim.tms.iam.domain.RoleCatalogueRow;
import com.ebim.tms.shared.api.PageQuery;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The statements behind user administration (people, memberships and their roles). Implemented by
 * {@code UserAdministrationRepository} in {@code infrastructure}; the method names are its own, so the statement
 * each call runs is obvious from the call site.
 *
 * <p>Every read of the people list is limited to memberships that reach the company (its own, or the
 * organization's above it), and every membership write names the company, so an organization-wide membership is
 * never changed from a company's screen.
 */
public interface UserAdministrationStorePort {

    /**
     * One page of the people who can act in this company.
     *
     * @param search matched case-insensitively against the email and the full name; already lower-cased and
     *     wrapped in {@code %} by the caller, or {@code null}
     * @param active {@code null} for "any", otherwise the membership's own active flag
     */
    List<AdministeredUserRow> listUsers(UUID organizationId, UUID companyId, String search, Boolean active,
            PageQuery pageQuery);

    long countUsers(UUID organizationId, UUID companyId, String search, Boolean active);

    /** One membership of this company, or of the organization above it, by its own id. */
    Optional<AdministeredUserRow> findUser(UUID organizationId, UUID companyId, UUID membershipId);

    /**
     * The role codes held by each of the given memberships, batched - one statement for a whole page, never one
     * per row. Memberships with no roles are absent from the map rather than present with an empty list.
     */
    Map<UUID, List<String>> roleCodesOf(Collection<UUID> membershipIds);

    List<String> roleCodesOf(UUID membershipId);

    List<RoleCatalogueRow> findRoleCatalogue();

    /**
     * Resolves role codes to ids, dropping anything the catalogue does not hold. The caller compares sizes and
     * refuses the request rather than silently granting a subset.
     */
    Map<String, RoleReference> findRolesByCode(Set<String> codes);

    Optional<ExistingAppUser> findAppUserByEmail(String email);

    /** The profile behind a membership, for the invitation email (ADR-031). */
    Optional<ExistingAppUser> findAppUserById(UUID appUserId);

    /** @return whether the profile is now linked to {@code authUserId} (false: it already had an account) */
    boolean linkAuthAccount(UUID appUserId, UUID authUserId);

    UUID insertAppUser(String email, String fullName, UUID actorId);

    int updateAppUserName(UUID appUserId, String fullName, UUID actorId);

    Optional<ExistingMembership> findCompanyMembership(UUID appUserId, UUID organizationId, UUID companyId);

    UUID insertMembership(UUID appUserId, UUID organizationId, UUID companyId, UUID carrierId, UUID driverId,
            UUID actorId);

    int setMembershipCarrier(UUID membershipId, UUID companyId, UUID carrierId, UUID driverId, UUID actorId);

    /** @return the number of rows changed - zero when the membership is organization-wide */
    int setMembershipActive(UUID membershipId, UUID companyId, boolean active, UUID actorId);

    /** Replaces the roles of one membership wholesale, in the caller's transaction. */
    void replaceMembershipRoles(UUID membershipId, Collection<UUID> roleIds, UUID actorId);

    /**
     * The other active login of a fleet driver in this company, if any (ADR-044:
     * {@code ux_membership_driver_active}), so the screen can name the conflict instead of failing on the index.
     */
    Optional<String> activeLoginOfDriver(UUID companyId, UUID driverId, UUID exceptMembershipId);

    /** A role resolved by code, with the scope level that decides whether it may be granted here. */
    record RoleReference(UUID id, String code, String scopeLevel) {

        public boolean assignableToCompanyMembership() {
            return RoleCatalogueRow.SCOPE_COMPANY.equals(scopeLevel);
        }

        /** A role only a carrier operator membership may hold (ADR-018). */
        public boolean carrierRole() {
            return RoleCatalogueRow.SCOPE_CARRIER.equals(scopeLevel);
        }

        /** A role only a driver membership may hold (ADR-044). */
        public boolean driverRole() {
            return RoleCatalogueRow.SCOPE_DRIVER.equals(scopeLevel);
        }
    }

    /** An existing {@code tms.app_user} found by email - the invite path's "this person is already here". */
    /** @param authUserId the Supabase Auth account, or null while the profile has none (ADR-012) */
    record ExistingAppUser(UUID id, String email, String fullName, boolean active, UUID authUserId) {}

    /** An existing company-scoped membership, active or revoked. */
    record ExistingMembership(UUID id, boolean active, UUID carrierId, UUID driverId) {}
}
