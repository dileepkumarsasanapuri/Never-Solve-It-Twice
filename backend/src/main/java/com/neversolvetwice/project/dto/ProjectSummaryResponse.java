package com.neversolvetwice.project.dto;

import com.neversolvetwice.project.entity.ProjectRole;
import com.neversolvetwice.project.entity.ProjectStatus;

import java.time.Instant;
import java.util.UUID;

public record ProjectSummaryResponse(
        UUID id,
        UUID organizationId,
        String name,
        String slug,
        String description,
        ProjectRole role,
        boolean canReview,
        ProjectStatus status,
        Instant createdAt) {
}