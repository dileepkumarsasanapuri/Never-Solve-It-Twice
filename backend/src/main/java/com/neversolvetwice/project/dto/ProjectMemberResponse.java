package com.neversolvetwice.project.dto;

import com.neversolvetwice.project.entity.ProjectRole;

import java.time.Instant;
import java.util.UUID;

public record ProjectMemberResponse(
        UUID projectId,
        UUID userId,
        String email,
        ProjectRole role,
        boolean canReview,
        Instant createdAt) {
}