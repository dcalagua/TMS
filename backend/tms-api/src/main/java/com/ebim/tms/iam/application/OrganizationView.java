package com.ebim.tms.iam.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.UUID;

/** The organization a company belongs to, for display and grouping in the company switcher. */
@DeclaredNullability
public record OrganizationView(UUID id, String code, String name) {}
