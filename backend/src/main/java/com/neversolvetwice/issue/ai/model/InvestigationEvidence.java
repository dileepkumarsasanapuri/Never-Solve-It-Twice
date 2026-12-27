package com.neversolvetwice.issue.ai.model;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record InvestigationEvidence(
        UUID learningId,
        int revision,
        KnowledgeApplicability applicability,
        String applicabilityReason,
        String problem,
        String symptoms,
        String component,
        String rootCause,
        String resolutionSteps,
        String preconditions,
        List<String> affectedVersions,
        String verification,
        String limitations,
        String rollback,
        List<String> tags) {

    public InvestigationEvidence {

        Objects.requireNonNull(
                learningId,
                "Learning ID cannot be null.");

        Objects.requireNonNull(
                applicability,
                "Knowledge applicability cannot be null.");

        Objects.requireNonNull(
                applicabilityReason,
                "Applicability reason cannot be null.");

        Objects.requireNonNull(
                problem,
                "Knowledge problem cannot be null.");

        if (revision < 1) {
            throw new IllegalArgumentException(
                    "Knowledge revision must be at least 1.");
        }

        if (applicabilityReason.isBlank()) {
            throw new IllegalArgumentException(
                    "Applicability reason cannot be blank.");
        }

        if (problem.isBlank()) {
            throw new IllegalArgumentException(
                    "Knowledge problem cannot be blank.");
        }

        affectedVersions = List.copyOf(
                Objects.requireNonNull(affectedVersions));

        tags = List.copyOf(
                Objects.requireNonNull(tags));

        applicabilityReason = applicabilityReason.trim();
        problem = problem.trim();
    }
}