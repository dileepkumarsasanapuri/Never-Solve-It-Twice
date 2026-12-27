package com.neversolvetwice.issue.ai.model;

import java.util.Objects;

public record KnowledgeApplicabilityAssessment(
        KnowledgeApplicability applicability,
        String reason) {

    public KnowledgeApplicabilityAssessment {
        Objects.requireNonNull(applicability);
        Objects.requireNonNull(reason);

        if (reason.isBlank()) {
            throw new IllegalArgumentException(
                    "Applicability reason cannot be blank.");
        }

        reason = reason.trim();
    }
}