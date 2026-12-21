package com.ebim.tms.iam.application;

import com.ebim.tms.iam.domain.RoleCatalogueRow;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One role of the system catalogue, as the access screen offers it.
 *
 * <p>{@code permissionCodes} travels with the role so the screen can show what is about to be
 * granted. That is not a disclosure problem - the catalogue is the same for every installation and
 * is published in {@code docs/security/AUTHORIZATION_MODEL.md} - and it is the difference between
 * an administrator picking "PLANNER" because it sounds right and picking it because they can see it
 * carries {@code orders.order:manage}.
 *
 * @param assignable whether this role may be attached to a company-scoped membership. An
 *     {@code ORGANIZATION} role attached to one grants nothing at all, because the identity query
 *     discards that pairing - so the picker shows it greyed with the reason rather than letting an
 *     administrator save a grant that silently does nothing. {@code UserAdministrationService}
 *     refuses it server-side too.
 */
@DeclaredNullability
public record RoleView(
        String code,
        String name,
        @Nullable String description,
        ScopeLevel scopeLevel,
        boolean assignable,
        List<String> permissionCodes) {

    /** The kinds of membership a role is meant for - {@code ck_role_scope_level}. */
    public enum ScopeLevel { ORGANIZATION, COMPANY, CARRIER, DRIVER }

    public static RoleView from(RoleCatalogueRow row) {
        return new RoleView(
                row.code(),
                row.name(),
                row.description(),
                ScopeLevel.valueOf(row.scopeLevel()),
                row.assignableFromCompanyScreen(),
                row.permissionCodes());
    }
}
