package com.neversolvetwice.knowledge.dto;

import java.util.UUID;

public record SourceIssueResponse(
        UUID id,
        String title,
        String component,
        String affectedVersion) {
}