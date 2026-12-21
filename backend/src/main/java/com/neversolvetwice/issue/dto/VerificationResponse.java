package com.neversolvetwice.issue.dto;

import com.neversolvetwice.issue.entity.VerificationOutcome;

import java.time.Instant;
import java.util.UUID;

public record VerificationResponse(
        UUID id,
        UUID organizationId,
        UUID projectId,
        UUID resolutionId,
        UUID verifierId,
        String method,
        VerificationOutcome outcome,
        String evidenceSummary,
        String evidenceReference,
        Instant verifiedAt,
        Instant createdAt) {
}