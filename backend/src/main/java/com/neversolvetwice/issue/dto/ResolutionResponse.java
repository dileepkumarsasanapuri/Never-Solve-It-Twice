package com.neversolvetwice.issue.dto;

import com.neversolvetwice.issue.entity.ResolutionStatus;

import java.time.Instant;
import java.util.UUID;

public record ResolutionResponse(
        UUID id,
        UUID organizationId,
        UUID projectId,
        UUID issueId,
        UUID authorId,
        String changeSummary,
        String resolutionSteps,
        ResolutionStatus status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}