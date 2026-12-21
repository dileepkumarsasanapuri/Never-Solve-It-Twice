
package com.neversolvetwice.issue.entity;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IssueTest {

    private Issue createIssue() {
        return new Issue(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Application login failure",
                "Users cannot log in after token refresh.",
                "authentication",
                "TOKEN_REFRESH_FAILURE",
                "Production",
                "1.0.0");
    }

    @Test
    void shouldStartWithOpenStatus() {
        Issue issue = createIssue();

        assertEquals(IssueStatus.OPEN, issue.getStatus());
    }

    @Test
    void shouldAllowOpenToAnalysisQueued() {
        Issue issue = createIssue();

        issue.transitionTo(IssueStatus.ANALYSIS_QUEUED);

        assertEquals(IssueStatus.ANALYSIS_QUEUED, issue.getStatus());
    }

    @Test
    void shouldAllowAnalysisQueuedToAnalyzing() {
        Issue issue = createIssue();
        issue.transitionTo(IssueStatus.ANALYSIS_QUEUED);

        issue.transitionTo(IssueStatus.ANALYZING);

        assertEquals(IssueStatus.ANALYZING, issue.getStatus());
    }

    @Test
    void shouldAllowAnalysisQueuedToRestoreOpenStatus() {
        Issue issue = createIssue();
        issue.transitionTo(IssueStatus.ANALYSIS_QUEUED);

        issue.transitionTo(IssueStatus.OPEN);

        assertEquals(IssueStatus.OPEN, issue.getStatus());
    }

    @Test
    void shouldAllowResolvedIssueToBeReopened() {
        Issue issue = createIssue();
        issue.transitionTo(IssueStatus.RESOLVED);

        issue.transitionTo(IssueStatus.REOPENED);

        assertEquals(IssueStatus.REOPENED, issue.getStatus());
    }

    @Test
    void shouldAllowClosedIssueToBeReopened() {
        Issue issue = createIssue();
        issue.transitionTo(IssueStatus.CLOSED);

        issue.transitionTo(IssueStatus.REOPENED);

        assertEquals(IssueStatus.REOPENED, issue.getStatus());
    }

    @Test
    void shouldRejectOpenDirectlyToAnalyzing() {
        Issue issue = createIssue();

        assertThrows(
                IllegalStateException.class,
                () -> issue.transitionTo(IssueStatus.ANALYZING));

        assertEquals(IssueStatus.OPEN, issue.getStatus());
    }

    @Test
    void shouldRejectClosedDirectlyToResolved() {
        Issue issue = createIssue();
        issue.transitionTo(IssueStatus.CLOSED);

        assertThrows(
                IllegalStateException.class,
                () -> issue.transitionTo(IssueStatus.RESOLVED));

        assertEquals(IssueStatus.CLOSED, issue.getStatus());
    }

    @Test
    void shouldRejectNullTargetStatus() {
        Issue issue = createIssue();

        assertThrows(
                IllegalArgumentException.class,
                () -> issue.transitionTo(null));

        assertEquals(IssueStatus.OPEN, issue.getStatus());
    }
}
