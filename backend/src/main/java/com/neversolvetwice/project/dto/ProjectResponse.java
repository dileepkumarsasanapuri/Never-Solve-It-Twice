package com.neversolvetwice.project.dto;

import com.neversolvetwice.project.entity.ProjectStatus;

import java.time.Instant;
import java.util.UUID;

public record ProjectResponse(
        UUID id,
        UUID organizationId,
        String name,
        String slug,
        String description,
        UUID createdBy,
        ProjectStatus status,
        Instant createdAt) {
}