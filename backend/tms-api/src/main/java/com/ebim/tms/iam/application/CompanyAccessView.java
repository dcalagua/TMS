package com.ebim.tms.iam.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One company the caller may operate in, with the access they hold there.
 *
 * <p>Both lists are UX input, not grants. {@code permissions} are the fine-grained
 * {@code resource:action} codes the backend actually enforces; {@code capabilities} are the
 * coarse module names derived from them, which is what a menu or a toolbar keys on. Editing
 * either one in the browser changes nothing - every endpoint re-checks server-side, against
 * the company selected by the {@code X-Company-Id} header.
 */
@DeclaredNullability
public record CompanyAccessView(
        UUID id,
        String code,
        String name,
        String timeZone,
        /**
         * ISO 3166-1 alpha-2 of {@code company_settings.default_country} (V34), {@code PE} when the
         * row is missing - what a new location's country and the forms' defaults start from (D1).
         */
        String defaultCountry,
        OrganizationView organization,
        List<String> permissions,
        List<String> capabilities,
        /** The carrier this account acts for here (ADR-018); null for everyone but carrier users. */
        @Nullable UUID carrierId,
        @Nullable String carrierName,
        /** The fleet driver this login is (ADR-044), or null for anyone but a carrier's driver. */
        @Nullable UUID driverId,
        @Nullable String driverName,
        /** The organization's operational state (lifecycle.v1, ADR-021): the banner's input, never a grant. */
        OperationalStatusView operationalStatus) {}
