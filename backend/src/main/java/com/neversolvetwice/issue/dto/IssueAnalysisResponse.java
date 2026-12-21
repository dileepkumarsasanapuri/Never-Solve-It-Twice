
package com.neversolvetwice.issue.dto;

import com.neversolvetwice.issue.entity.IssueAnalysisStatus;

import java.time.Instant;
import java.util.UUID;

public record IssueAnalysisResponse(
        UUID id,
        UUID organizationId,
        UUID projectId,
        UUID issueId,
        UUID requestedBy,
        IssueAnalysisStatus status,
        int attemptNumber,
        String provider,
        String model,
        String result,
        String errorCode,
        String errorMessage,
        Instant startedAt,
        Instant completedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
