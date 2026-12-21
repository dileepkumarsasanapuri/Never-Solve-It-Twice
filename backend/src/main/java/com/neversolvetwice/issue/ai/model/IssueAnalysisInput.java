package com.neversolvetwice.issue.ai.model;

import java.util.Objects;

public record IssueAnalysisInput(
        String title,
        String description,
        String component,
        String errorSignature,
        String environment,
        String affectedVersion) {

    public IssueAnalysisInput {
        Objects.requireNonNull(title, "Issue title cannot be null.");
        Objects.requireNonNull(description, "Issue description cannot be null.");

        if (title.isBlank()) {
            throw new IllegalArgumentException("Issue title cannot be blank.");
        }

        if (description.isBlank()) {
            throw new IllegalArgumentException(
                    "Issue description cannot be blank.");
        }

        title = title.trim();
        description = description.trim();
    }
}