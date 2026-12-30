package com.neversolvetwice.knowledge.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class LearningProposalApprovalTest {

        @Test
        void approveShouldRecordApprovalMetadataAndPreservePendingIndexing() {
                UUID proposerId = UUID.randomUUID();
                UUID reviewerId = UUID.randomUUID();

                LearningProposal proposal = createProposal(proposerId);
                proposal.submitForReview();

                proposal.approve(reviewerId);

                assertThat(proposal.getLifecycleStatus())
                                .isEqualTo(LearningLifecycleStatus.APPROVED);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.PENDING);

                assertThat(proposal.getApprovedBy())
                                .isEqualTo(reviewerId);

                assertThat(proposal.getApprovedRevision())
                                .isEqualTo(1);

                assertThat(proposal.getApprovedAt())
                                .isNotNull();
        }

        @Test
        void approveShouldRejectProposalNotPendingReview() {
                LearningProposal proposal = createProposal(UUID.randomUUID());

                assertThatThrownBy(() -> proposal.approve(UUID.randomUUID()))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("pending review");
        }

        @Test
        void approveShouldRejectProposerAsReviewer() {
                UUID proposerId = UUID.randomUUID();

                LearningProposal proposal = createProposal(proposerId);
                proposal.submitForReview();

                assertThatThrownBy(() -> proposal.approve(proposerId))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("cannot approve");
        }

        @Test
        void approveShouldRejectNullReviewer() {
                LearningProposal proposal = createProposal(UUID.randomUUID());
                proposal.submitForReview();

                assertThatThrownBy(() -> proposal.approve(null))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("Reviewer ID");
        }

        @Test
        void startIndexingShouldMoveApprovedProposalToProcessing() {
                LearningProposal proposal = createApprovedProposal();

                proposal.startIndexing(1);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.PROCESSING);
        }

        @Test
        void markIndexedShouldMoveProcessingProposalToIndexed() {
                LearningProposal proposal = createApprovedProposal();
                proposal.startIndexing(1);

                proposal.markIndexed(1);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.INDEXED);
        }

        @Test
        void indexingRetryShouldAllowProposalToBeProcessedAgain() {
                LearningProposal proposal = createApprovedProposal();
                proposal.startIndexing(1);

                proposal.markIndexingRetry(1);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.RETRYING);

                proposal.startIndexing(1);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.PROCESSING);
        }

        @Test
        void markIndexingFailedShouldAcceptProcessingProposal() {
                LearningProposal proposal = createApprovedProposal();
                proposal.startIndexing(1);

                proposal.markIndexingFailed(1);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.FAILED);
        }

        @Test
        void markIndexingFailedShouldAcceptRetryingProposal() {
                LearningProposal proposal = createApprovedProposal();
                proposal.startIndexing(1);
                proposal.markIndexingRetry(1);

                proposal.markIndexingFailed(1);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.FAILED);
        }

        @Test
        void markIndexingRetryShouldAcceptPendingProposal() {
                LearningProposal proposal = createApprovedProposal();

                proposal.markIndexingRetry(1);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.RETRYING);
        }

        @Test
        void markIndexingFailedShouldAcceptPendingProposal() {
                LearningProposal proposal = createApprovedProposal();

                proposal.markIndexingFailed(1);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.FAILED);
        }

        @Test
        void markIndexingRetryShouldRejectAlreadyIndexedProposal() {
                LearningProposal proposal = createApprovedProposal();
                proposal.startIndexing(1);
                proposal.markIndexed(1);

                assertThatThrownBy(() -> proposal.markIndexingRetry(1))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("pending, processing, or retrying");
        }

        @Test
        void startIndexingShouldRejectProposalNotApproved() {
                LearningProposal proposal = createProposal(UUID.randomUUID());

                assertThatThrownBy(() -> proposal.startIndexing(1))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("Only approved proposals");
        }

        @Test
        void startIndexingShouldRejectOutdatedRevision() {
                LearningProposal proposal = createApprovedProposal();

                assertThatThrownBy(() -> proposal.startIndexing(2))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("does not match");
        }

        @Test
        void markIndexedShouldRejectOutdatedRevision() {
                LearningProposal proposal = createApprovedProposal();
                proposal.startIndexing(1);

                assertThatThrownBy(() -> proposal.markIndexed(2))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("does not match");
        }

        @Test
        void markIndexedShouldRejectProposalNotBeingProcessed() {
                LearningProposal proposal = createApprovedProposal();

                assertThatThrownBy(() -> proposal.markIndexed(1))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("being processed");
        }

        @Test
        void revokeShouldRecordMetadataForApprovedLearning() {
                LearningProposal proposal = createApprovedProposal();
                UUID revokerId = UUID.randomUUID();

                proposal.revoke(revokerId, "  Superseded by newer guidance.  ");

                assertThat(proposal.getLifecycleStatus())
                                .isEqualTo(LearningLifecycleStatus.REVOKED);
                assertThat(proposal.getRevokedBy()).isEqualTo(revokerId);
                assertThat(proposal.getRevokedAt()).isNotNull();
                assertThat(proposal.getRevocationReason())
                                .isEqualTo("Superseded by newer guidance.");
        }

        @Test
        void revokeShouldRejectNonApprovedOrBlankReason() {
                LearningProposal draft = createProposal(UUID.randomUUID());

                assertThatThrownBy(() -> draft.revoke(UUID.randomUUID(), "Outdated"))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("approved");

                LearningProposal approved = createApprovedProposal();

                assertThatThrownBy(() -> approved.revoke(UUID.randomUUID(), "   "))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("reason");
        }

        @Test
        void retryIndexingShouldTransitionFailedApprovedProposalToRetrying() {
                LearningProposal proposal = createApprovedProposal();
                proposal.startIndexing(1);
                proposal.markIndexingFailed(1);

                proposal.retryIndexing(1);

                assertThat(proposal.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.RETRYING);
        }

        @Test
        void retryIndexingShouldRejectNonFailedProposal() {
                LearningProposal proposal = createApprovedProposal();

                assertThatThrownBy(() -> proposal.retryIndexing(1))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("failed");
        }

        @Test
        void requestReindexShouldAllowIndexedAndFailedApprovedProposals() {
                LearningProposal indexed = createApprovedProposal();
                indexed.startIndexing(1);
                indexed.markIndexed(1);

                indexed.requestReindex(1);
                assertThat(indexed.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.RETRYING);

                LearningProposal failed = createApprovedProposal();
                failed.startIndexing(1);
                failed.markIndexingFailed(1);

                failed.requestReindex(1);
                assertThat(failed.getIndexingStatus())
                                .isEqualTo(LearningIndexingStatus.RETRYING);
        }

        @Test
        void startIndexingShouldRejectAlreadyIndexedProposal() {
                LearningProposal proposal = createApprovedProposal();
                proposal.startIndexing(1);
                proposal.markIndexed(1);

                assertThatThrownBy(() -> proposal.startIndexing(1))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("pending or retrying");
        }

        @Test
        void markSupersededAndMarkSupersedesShouldLinkApprovedProposalsAndPreserveMetadata() {
                UUID oldId = UUID.randomUUID();
                UUID replacementId = UUID.randomUUID();

                LearningProposal oldProposal = createApprovedProposal();
                oldProposal.startIndexing(1);
                oldProposal.markIndexed(1);
                org.springframework.test.util.ReflectionTestUtils.setField(oldProposal, "id", oldId);

                UUID approvedBy = oldProposal.getApprovedBy();
                Integer approvedRevision = oldProposal.getApprovedRevision();
                var approvedAt = oldProposal.getApprovedAt();
                int revision = oldProposal.getRevision();

                LearningProposal replacement = createApprovedProposal();
                replacement.startIndexing(1);
                replacement.markIndexed(1);
                org.springframework.test.util.ReflectionTestUtils.setField(replacement, "id", replacementId);

                oldProposal.markSuperseded(replacementId);
                replacement.markSupersedes(oldId);

                assertThat(oldProposal.getLifecycleStatus())
                                .isEqualTo(LearningLifecycleStatus.SUPERSEDED);
                assertThat(oldProposal.getSupersededByLearningId())
                                .isEqualTo(replacementId);
                assertThat(oldProposal.getApprovedBy()).isEqualTo(approvedBy);
                assertThat(oldProposal.getApprovedRevision()).isEqualTo(approvedRevision);
                assertThat(oldProposal.getApprovedAt()).isEqualTo(approvedAt);
                assertThat(oldProposal.getIndexingStatus()).isEqualTo(LearningIndexingStatus.INDEXED);
                assertThat(oldProposal.getRevision()).isEqualTo(revision);

                assertThat(replacement.getLifecycleStatus())
                                .isEqualTo(LearningLifecycleStatus.APPROVED);
                assertThat(replacement.getSupersedesLearningId()).isEqualTo(oldId);
        }

        @Test
        void markSupersededShouldRejectInvalidStatesAndIds() {
                LearningProposal draft = createProposal(UUID.randomUUID());
                assertThatThrownBy(() -> draft.markSuperseded(UUID.randomUUID()))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("Only approved learnings");

                LearningProposal approved = createApprovedProposal();
                UUID selfId = UUID.randomUUID();
                org.springframework.test.util.ReflectionTestUtils.setField(approved, "id", selfId);

                assertThatThrownBy(() -> approved.markSuperseded(null))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("required");

                assertThatThrownBy(() -> approved.markSuperseded(selfId))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("itself");

                approved.markSuperseded(UUID.randomUUID());
                assertThatThrownBy(() -> approved.markSuperseded(UUID.randomUUID()))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("Only approved learnings");
        }

        @Test
        void markSupersedesShouldRejectInvalidStatesAndIds() {
                LearningProposal draft = createProposal(UUID.randomUUID());
                assertThatThrownBy(() -> draft.markSupersedes(UUID.randomUUID()))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("Only approved learnings");

                LearningProposal approved = createApprovedProposal();
                UUID selfId = UUID.randomUUID();
                org.springframework.test.util.ReflectionTestUtils.setField(approved, "id", selfId);

                assertThatThrownBy(() -> approved.markSupersedes(null))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("required");

                assertThatThrownBy(() -> approved.markSupersedes(selfId))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("itself");

                approved.markSupersedes(UUID.randomUUID());
                assertThatThrownBy(() -> approved.markSupersedes(UUID.randomUUID()))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("already supersedes");
        }

        private LearningProposal createApprovedProposal() {
                LearningProposal proposal = createProposal(UUID.randomUUID());
                proposal.submitForReview();
                proposal.approve(UUID.randomUUID());
                return proposal;
        }

        private LearningProposal createProposal(UUID proposerId) {
                return new LearningProposal(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                proposerId,
                                "Incorrect premium calculation",
                                "Premium is calculated incorrectly",
                                "Premium",
                                "Incorrect calculation rule",
                                "Corrected the calculation",
                                null,
                                new String[] { "1.0" },
                                "Regression test passed",
                                null,
                                null,
                                new String[] { "premium" });
        }
}