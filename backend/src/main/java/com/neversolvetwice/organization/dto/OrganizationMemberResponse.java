package com.neversolvetwice.organization.dto;

import com.neversolvetwice.organization.entity.OrganizationRole;

import java.time.Instant;
import java.util.UUID;

public record OrganizationMemberResponse(
        UUID organizationId,
        UUID userId,
        String email,
        OrganizationRole role,
        Instant createdAt) {
}