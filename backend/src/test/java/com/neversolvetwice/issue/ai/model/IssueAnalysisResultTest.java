package com.neversolvetwice.issue.ai.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IssueAnalysisResultTest {

    @Test
    void shouldCreateResultWithValidValues() {
        IssueAnalysisResult result = new IssueAnalysisResult(
                "Premium calculation issue",
                "Incorrect renewal calculation logic",
                List.of("Incorrect calculation path"),
                List.of("Inspect renewal calculation"),
                List.of("Correct the calculation logic"),
                0.92);

        assertEquals("Premium calculation issue", result.summary());
        assertEquals(
                "Incorrect renewal calculation logic",
                result.probableRootCause());
        assertEquals(1, result.contributingFactors().size());
        assertEquals(1, result.investigationSteps().size());
        assertEquals(1, result.suggestedFixes().size());
        assertEquals(0.92, result.confidence());
    }

    @Test
    void shouldTrimSummaryAndRootCause() {
        IssueAnalysisResult result = new IssueAnalysisResult(
                "  Summary  ",
                "  Root cause  ",
                List.of(),
                List.of("  Inspect logs  "),
                List.of(),
                0.75);

        assertEquals("Summary", result.summary());
        assertEquals("Root cause", result.probableRootCause());
        assertEquals(List.of("Inspect logs"), result.investigationSteps());
    }

    @Test
    void shouldRejectNullSummary() {
        assertThrows(
                NullPointerException.class,
                () -> new IssueAnalysisResult(
                        null, "Root cause",
                        List.of(), List.of(), List.of(), 0.5));
    }

    @Test
    void shouldRejectNullRootCause() {
        assertThrows(
                NullPointerException.class,
                () -> new IssueAnalysisResult(
                        "Summary", null,
                        List.of(), List.of(), List.of(), 0.5));
    }

    @Test
    void shouldRejectBlankSummary() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueAnalysisResult(
                        "   ", "Root cause",
                        List.of(), List.of(), List.of(), 0.5));
    }

    @Test
    void shouldRejectBlankRootCause() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueAnalysisResult(
                        "Summary", "   ",
                        List.of(), List.of(), List.of(), 0.5));
    }

    @Test
    void shouldRejectConfidenceBelowZero() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueAnalysisResult(
                        "Summary", "Root cause",
                        List.of(), List.of("Inspect logs"), List.of(), -0.1));
    }

    @Test
    void shouldRejectConfidenceAboveOne() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueAnalysisResult(
                        "Summary", "Root cause",
                        List.of(), List.of("Inspect logs"), List.of(), 1.1));
    }

    @Test
    void shouldRejectNaNConfidence() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueAnalysisResult(
                        "Summary", "Root cause",
                        List.of(), List.of("Inspect logs"), List.of(), Double.NaN));
    }

    @Test
    void shouldRejectInfiniteConfidence() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueAnalysisResult(
                        "Summary", "Root cause",
                        List.of(), List.of("Inspect logs"), List.of(),
                        Double.POSITIVE_INFINITY));
    }

    @Test
    void shouldDefensivelyCopyLists() {
        List<String> factors = new ArrayList<>();
        factors.add("Incorrect renewal logic");

        IssueAnalysisResult result = new IssueAnalysisResult(
                "Summary",
                "Root cause",
                factors,
                List.of("Inspect renewal logic"),
                List.of("Fix renewal logic"),
                0.8);

        factors.add("Unexpected additional factor");

        assertEquals(1, result.contributingFactors().size());

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.contributingFactors().add("Another factor"));
    }

    @Test
    void shouldRejectNullLists() {
        assertThrows(
                NullPointerException.class,
                () -> new IssueAnalysisResult(
                        "Summary",
                        "Root cause",
                        null,
                        List.of("Inspect logs"),
                        List.of(),
                        0.8));
    }

    @Test
    void shouldRejectEmptyInvestigationSteps() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new IssueAnalysisResult(
                        "Summary",
                        "Root cause",
                        List.of(),
                        List.of(),
                        List.of(),
                        0.5));
    }

    @Test
    void shouldRejectPlaceholderValues() {
        for (String placeholder : List.of("...", "…", "N/A", "na", "none", "null", "TBD", "todo", "Unknown")) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new IssueAnalysisResult(
                            placeholder,
                            "Root cause",
                            List.of(),
                            List.of("Inspect logs"),
                            List.of(),
                            0.5));

            assertThrows(
                    IllegalArgumentException.class,
                    () -> new IssueAnalysisResult(
                            "Summary",
                            placeholder,
                            List.of(),
                            List.of("Inspect logs"),
                            List.of(),
                            0.5));
        }
    }

    @Test
    void shouldOmitPlaceholderValuesFromOptionalLists() {
        IssueAnalysisResult result = new IssueAnalysisResult(
                "Connection error without stack trace",
                "The root cause remains undetermined.",
                List.of("Unknown", "Intermittent timeout"),
                List.of("Collect full connection pool logs"),
                List.of("None"),
                0.2);

        assertEquals(List.of("Intermittent timeout"), result.contributingFactors());
        assertEquals(List.of(), result.suggestedFixes());
    }

    @Test
    void shouldAcceptMeaningfulUncertaintyStatement() {
        IssueAnalysisResult result = new IssueAnalysisResult(
                "Connection error without stack trace",
                "The root cause remains undetermined because the calculation inputs are unavailable.",
                List.of(),
                List.of("Collect full connection pool logs"),
                List.of(),
                0.2);

        assertEquals(
                "The root cause remains undetermined because the calculation inputs are unavailable.",
                result.probableRootCause());
    }
}