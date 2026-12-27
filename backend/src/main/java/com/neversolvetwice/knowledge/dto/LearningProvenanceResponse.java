package com.neversolvetwice.knowledge.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record LearningProvenanceResponse(
        UUID proposerId,
        UUID approvedBy,
        Instant approvedAt,
        SourceIssueResponse sourceIssue,
        SourceResolutionResponse sourceResolution,
        List<VerificationProvenanceResponse> verifications,
        List<ReviewProvenanceResponse> reviews) {
}