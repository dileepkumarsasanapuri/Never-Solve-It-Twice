package com.neversolvetwice.issue.entity;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IssueAnalysisTest {

    private IssueAnalysis createAnalysis() {
        return new IssueAnalysis(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                1);
    }

    private UUID startAnalysis(IssueAnalysis analysis) {
        UUID claimToken = UUID.randomUUID();

        analysis.start(
                "test-provider",
                "test-model",
                claimToken,
                Instant.now().plus(Duration.ofMinutes(2)));

        return claimToken;
    }

    @Test
    void shouldCreateAnalysisWithQueuedStatus() {
        IssueAnalysis analysis = createAnalysis();

        assertThat(analysis.getStatus())
                .isEqualTo(IssueAnalysisStatus.QUEUED);

        assertThat(analysis.getAttemptNumber()).isEqualTo(1);
        assertThat(analysis.getStartedAt()).isNull();
        assertThat(analysis.getCompletedAt()).isNull();
        assertThat(analysis.getClaimToken()).isNull();
        assertThat(analysis.getLeaseExpiresAt()).isNull();
    }

    @Test
    void shouldStartQueuedAnalysisWithClaimOwnership() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysis(analysis);

        assertThat(analysis.getStatus())
                .isEqualTo(IssueAnalysisStatus.PROCESSING);

        assertThat(analysis.getProvider()).isEqualTo("test-provider");
        assertThat(analysis.getModel()).isEqualTo("test-model");
        assertThat(analysis.getStartedAt()).isNotNull();
        assertThat(analysis.getCompletedAt()).isNull();
        assertThat(analysis.getClaimToken()).isEqualTo(claimToken);
        assertThat(analysis.getLeaseExpiresAt()).isAfter(Instant.now());
    }

    @Test
    void shouldCompleteProcessingAnalysisWithValidClaim() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysis(analysis);

        String result = """
                {
                    "problemSummary": "Incorrect premium calculation",
                    "confidence": 0.95
                }
                """;

        analysis.complete(claimToken, result);

        assertThat(analysis.getStatus())
                .isEqualTo(IssueAnalysisStatus.COMPLETED);

        assertThat(analysis.getResult()).isEqualTo(result);
        assertThat(analysis.getCompletedAt()).isNotNull();
        assertThat(analysis.getErrorCode()).isNull();
        assertThat(analysis.getErrorMessage()).isNull();
        assertThat(analysis.getClaimToken()).isNull();
        assertThat(analysis.getLeaseExpiresAt()).isNull();
    }

    @Test
    void shouldFailProcessingAnalysisWithValidClaim() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysis(analysis);

        analysis.fail(
                claimToken,
                "AI_PROVIDER_ERROR",
                "Provider request failed");

        assertThat(analysis.getStatus())
                .isEqualTo(IssueAnalysisStatus.FAILED);

        assertThat(analysis.getErrorCode())
                .isEqualTo("AI_PROVIDER_ERROR");

        assertThat(analysis.getErrorMessage())
                .isEqualTo("Provider request failed");

        assertThat(analysis.getResult()).isNull();
        assertThat(analysis.getCompletedAt()).isNotNull();
        assertThat(analysis.getClaimToken()).isNull();
        assertThat(analysis.getLeaseExpiresAt()).isNull();
    }

    @Test
    void shouldNotStartAnalysisMoreThanOnce() {
        IssueAnalysis analysis = createAnalysis();
        startAnalysis(analysis);

        assertThatThrownBy(() -> analysis.start(
                "another-provider",
                "another-model",
                UUID.randomUUID(),
                Instant.now().plus(Duration.ofMinutes(2))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectNullClaimTokenWhenStarting() {
        IssueAnalysis analysis = createAnalysis();

        assertThatThrownBy(() -> analysis.start(
                "test-provider",
                "test-model",
                null,
                Instant.now().plus(Duration.ofMinutes(2))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectExpiredLeaseWhenStarting() {
        IssueAnalysis analysis = createAnalysis();

        assertThatThrownBy(() -> analysis.start(
                "test-provider",
                "test-model",
                UUID.randomUUID(),
                Instant.now().minusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectCompletionWithIncorrectClaimToken() {
        IssueAnalysis analysis = createAnalysis();
        startAnalysis(analysis);

        assertThatThrownBy(() -> analysis.complete(
                UUID.randomUUID(),
                "{\"summary\":\"Completed\"}"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectFailureWithIncorrectClaimToken() {
        IssueAnalysis analysis = createAnalysis();
        startAnalysis(analysis);

        assertThatThrownBy(() -> analysis.fail(
                UUID.randomUUID(),
                "AI_ANALYSIS_FAILED",
                "Analysis failed"))
                .isInstanceOf(IllegalStateException.class);
    }

    private UUID startAnalysisWithExpiredLease(IssueAnalysis analysis) {
        UUID claimToken = startAnalysis(analysis);
        ReflectionTestUtils.setField(
                analysis,
                "leaseExpiresAt",
                Instant.now().minusSeconds(1));
        return claimToken;
    }

    @Test
    void shouldRejectCompletionAfterLeaseExpires() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysisWithExpiredLease(analysis);

        assertThatThrownBy(() -> analysis.complete(
                claimToken,
                "{\"summary\":\"Completed\"}"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectFailureAfterLeaseExpires() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysisWithExpiredLease(analysis);

        assertThatThrownBy(() -> analysis.fail(
                claimToken,
                "AI_ANALYSIS_FAILED",
                "Analysis failed"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectBlankProviderWhenStarting() {
        IssueAnalysis analysis = createAnalysis();

        assertThatThrownBy(() -> analysis.start(
                " ",
                "test-model",
                UUID.randomUUID(),
                Instant.now().plus(Duration.ofMinutes(2))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectBlankResultWhenCompleting() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysis(analysis);

        assertThatThrownBy(() -> analysis.complete(claimToken, " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectBlankErrorCodeWhenFailing() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysis(analysis);

        assertThatThrownBy(() -> analysis.fail(
                claimToken,
                " ",
                "Provider request failed"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectBlankErrorMessageWhenFailing() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysis(analysis);

        assertThatThrownBy(() -> analysis.fail(
                claimToken,
                "AI_PROVIDER_ERROR",
                " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectCompletionAfterOwnershipWasCleared() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysis(analysis);

        analysis.complete(claimToken, "{\"summary\":\"Completed\"}");

        assertThatThrownBy(() -> analysis.complete(
                claimToken,
                "{\"summary\":\"Completed again\"}"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRenewLeaseWithValidClaim() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysis(analysis);

        Instant previousExpiry = analysis.getLeaseExpiresAt();
        Instant newExpiry = previousExpiry.plus(Duration.ofMinutes(2));

        analysis.renewLease(claimToken, newExpiry);

        assertThat(analysis.getStatus())
                .isEqualTo(IssueAnalysisStatus.PROCESSING);

        assertThat(analysis.getClaimToken()).isEqualTo(claimToken);
        assertThat(analysis.getLeaseExpiresAt()).isEqualTo(newExpiry);
        assertThat(analysis.getLeaseExpiresAt()).isAfter(previousExpiry);
    }

    @Test
    void shouldRejectLeaseRenewalWithIncorrectClaimToken() {
        IssueAnalysis analysis = createAnalysis();
        startAnalysis(analysis);

        Instant previousExpiry = analysis.getLeaseExpiresAt();

        assertThatThrownBy(() -> analysis.renewLease(
                UUID.randomUUID(),
                previousExpiry.plus(Duration.ofMinutes(2))))
                .isInstanceOf(IllegalStateException.class);

        assertThat(analysis.getLeaseExpiresAt()).isEqualTo(previousExpiry);
    }

    @Test
    void shouldRejectLeaseRenewalAfterLeaseExpires() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysisWithExpiredLease(analysis);

        assertThatThrownBy(() -> analysis.renewLease(
                claimToken,
                Instant.now().plus(Duration.ofMinutes(2))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectLeaseRenewalThatDoesNotExtendCurrentLease() {
        IssueAnalysis analysis = createAnalysis();
        UUID claimToken = startAnalysis(analysis);

        Instant previousExpiry = analysis.getLeaseExpiresAt();

        assertThatThrownBy(() -> analysis.renewLease(
                claimToken,
                previousExpiry))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(analysis.getLeaseExpiresAt()).isEqualTo(previousExpiry);
    }
}