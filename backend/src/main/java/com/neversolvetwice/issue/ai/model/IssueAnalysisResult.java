package com.neversolvetwice.issue.ai.model;

import java.util.List;
import java.util.Objects;

public record IssueAnalysisResult(
        String summary,
        String probableRootCause,
        List<String> contributingFactors,
        List<String> investigationSteps,
        List<String> suggestedFixes,
        double confidence) {

    public IssueAnalysisResult {

        Objects.requireNonNull(summary, "Summary cannot be null.");

        Objects.requireNonNull(
                probableRootCause,
                "Probable root cause cannot be null.");

        if (summary.isBlank() || probableRootCause.isBlank()) {
            throw new IllegalArgumentException(
                    "Summary and probable root cause cannot be blank.");
        }

        if (confidence < 0.0 || confidence > 1.0
                || !Double.isFinite(confidence)) {
            throw new IllegalArgumentException(
                    "Confidence must be between 0 and 1.");
        }

        contributingFactors = List.copyOf(
                Objects.requireNonNull(contributingFactors));

        investigationSteps = List.copyOf(
                Objects.requireNonNull(investigationSteps));

        suggestedFixes = List.copyOf(
                Objects.requireNonNull(suggestedFixes));

        summary = summary.trim();
        probableRootCause = probableRootCause.trim();
    }
}