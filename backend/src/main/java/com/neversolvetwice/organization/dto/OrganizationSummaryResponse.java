package com.neversolvetwice.organization.dto;

import com.neversolvetwice.organization.entity.OrganizationRole;

import java.util.UUID;

public record OrganizationSummaryResponse(
        UUID id,
        String name,
        String slug,
        OrganizationRole role) {
}