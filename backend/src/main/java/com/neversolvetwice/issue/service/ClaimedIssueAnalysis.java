package com.neversolvetwice.issue.service;

import java.util.UUID;

import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;

public record ClaimedIssueAnalysis(
                UUID analysisId,
                UUID claimToken,
                IssueAnalysisInput input) {
}