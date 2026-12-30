package com.neversolvetwice.issue.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.neversolvetwice.issue.repository.IssueAnalysisRepository;
import com.neversolvetwice.issue.repository.IssueRepository;
import com.neversolvetwice.issue.worker.config.AiWorkerProperties;

@ExtendWith(MockitoExtension.class)
class IssueAnalysisLifecycleServiceTest {

    @Mock
    private IssueAnalysisRepository issueAnalysisRepository;

    @Mock
    private IssueRepository issueRepository;

    @Test
    void shouldFailExhaustedExpiredLeasesBeforeRecoveringRetryableOnes() {
        AiWorkerProperties workerProperties = new AiWorkerProperties();
        workerProperties.setLeaseDuration(Duration.ofSeconds(120));

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

        IssueAnalysisLifecycleService service = new IssueAnalysisLifecycleService(
                issueAnalysisRepository,
                issueRepository,
                workerProperties,
                meterRegistry);

        when(issueAnalysisRepository.failExpiredLeases(any(Instant.class), eq(3)))
                .thenReturn(2);
        when(issueAnalysisRepository.recoverExpiredLeases(any(Instant.class), eq(3)))
                .thenReturn(1);
        when(issueAnalysisRepository.findNextQueuedForUpdateSkipLocked())
                .thenReturn(Optional.empty());

        Optional<ClaimedIssueAnalysis> result = service.claimNext("sarvam", "sarvam-105b");

        assertThat(result).isEmpty();
        assertThat(meterRegistry.counter("nst.ai.analysis.lease.failed").count()).isEqualTo(2.0);
        assertThat(meterRegistry.counter("nst.ai.analysis.lease.recovered").count()).isEqualTo(1.0);

        ArgumentCaptor<Instant> failNow = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> recoverNow = ArgumentCaptor.forClass(Instant.class);

        InOrder order = inOrder(issueAnalysisRepository);
        order.verify(issueAnalysisRepository)
                .failExpiredLeases(
                        failNow.capture(),
                        eq(IssueAnalysisLifecycleService.MAX_LEASE_RECOVERIES));
        order.verify(issueAnalysisRepository)
                .recoverExpiredLeases(
                        recoverNow.capture(),
                        eq(IssueAnalysisLifecycleService.MAX_LEASE_RECOVERIES));
        order.verify(issueAnalysisRepository).findNextQueuedForUpdateSkipLocked();

        assertThat(failNow.getValue()).isEqualTo(recoverNow.getValue());
    }
}
