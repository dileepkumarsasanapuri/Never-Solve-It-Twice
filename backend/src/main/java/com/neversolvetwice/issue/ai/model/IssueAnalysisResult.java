package com.neversolvetwice.issue.ai.model;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

public record IssueAnalysisResult(
        String summary,
        String probableRootCause,
        List<String> contributingFactors,
        List<String> investigationSteps,
        List<String> suggestedFixes,
        double confidence) {

    public IssueAnalysisResult {
        summary = validateText(summary, "Summary");
        probableRootCause = validateText(
                probableRootCause,
                "Probable root cause");

        contributingFactors = normalizeOptionalEntries(
                contributingFactors,
                "Contributing factors");

        investigationSteps = validateEntries(
                investigationSteps,
                "Investigation steps");

        suggestedFixes = normalizeOptionalEntries(
                suggestedFixes,
                "Suggested fixes");

        if (investigationSteps.isEmpty()) {
            throw new IllegalArgumentException(
                    "At least one investigation step is required.");
        }

        if (confidence < 0.0 || confidence > 1.0
                || !Double.isFinite(confidence)) {
            throw new IllegalArgumentException(
                    "Confidence must be between 0 and 1.");
        }
    }

    private static String validateText(String value, String field) {
        Objects.requireNonNull(value, field + " cannot be null.");

        String normalized = value.trim();

        if (normalized.isEmpty() || isPlaceholder(normalized)) {
            throw new IllegalArgumentException(
                    field + " must contain meaningful text.");
        }

        return normalized;
    }

    private static List<String> validateEntries(
            List<String> values,
            String field) {

        Objects.requireNonNull(values, field + " cannot be null.");

        return values.stream()
                .map(value -> validateText(value, field + " entry"))
                .toList();
    }

    private static List<String> normalizeOptionalEntries(
            List<String> values,
            String field) {

        Objects.requireNonNull(values, field + " cannot be null.");

        return values.stream()
                .map(value -> Objects.requireNonNull(
                        value,
                        field + " entry cannot be null.").trim())
                .filter(value -> !value.isEmpty() && !isPlaceholder(value))
                .toList();
    }

    private static boolean isPlaceholder(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);

        return switch (normalized) {
            case "...", "…", "n/a", "na", "none",
                    "null", "tbd", "todo", "unknown" -> true;
            default -> false;
        };
    }
}
