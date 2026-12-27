package com.neversolvetwice.issue.ai.model;

import java.util.List;
import java.util.Objects;

public record IssueInvestigationReport(
        int schemaVersion,
        IssueAnalysisResult analysis,
        KnowledgeRetrievalMode retrievalMode,
        List<InvestigationEvidence> evidence) {

    public static final int CURRENT_SCHEMA_VERSION = 1;

    public IssueInvestigationReport {
        if (schemaVersion < 1) {
            throw new IllegalArgumentException(
                    "Schema version must be at least 1.");
        }

        Objects.requireNonNull(
                analysis,
                "Analysis result cannot be null.");

        Objects.requireNonNull(
                retrievalMode,
                "Knowledge retrieval mode cannot be null.");

        evidence = List.copyOf(
                Objects.requireNonNull(
                        evidence,
                        "Investigation evidence cannot be null."));
    }

    public static IssueInvestigationReport create(
            IssueAnalysisResult analysis,
            KnowledgeRetrievalMode retrievalMode,
            List<InvestigationEvidence> evidence) {

        return new IssueInvestigationReport(
                CURRENT_SCHEMA_VERSION,
                analysis,
                retrievalMode,
                evidence);
    }
}