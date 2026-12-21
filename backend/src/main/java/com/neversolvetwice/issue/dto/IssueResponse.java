
package com.neversolvetwice.issue.dto;

import com.neversolvetwice.issue.entity.IssueStatus;

import java.time.Instant;
import java.util.UUID;

public record IssueResponse(
        UUID id,
        UUID organizationId,
        UUID projectId,
        UUID createdBy,
        String title,
        String description,
        String component,
        String errorSignature,
        String environment,
        String affectedVersion,
        IssueStatus status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
