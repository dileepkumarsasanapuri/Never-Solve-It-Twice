package com.neversolvetwice.issue.service;

import java.util.UUID;

import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;

public record ClaimedIssueAnalysis(
        UUID analysisId,
        UUID claimToken,
        UUID organizationId,
        UUID projectId,
        UUID issueId,
        UUID requestedBy,
        IssueAnalysisInput input) {
}
