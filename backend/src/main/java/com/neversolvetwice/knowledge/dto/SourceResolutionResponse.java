package com.neversolvetwice.knowledge.dto;

import java.util.UUID;

import com.neversolvetwice.issue.entity.ResolutionStatus;

public record SourceResolutionResponse(
        UUID id,
        UUID authorId,
        String changeSummary,
        ResolutionStatus status) {
}