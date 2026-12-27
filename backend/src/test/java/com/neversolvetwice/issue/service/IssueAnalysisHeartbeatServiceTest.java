package com.neversolvetwice.issue.service;

import com.neversolvetwice.issue.worker.config.AiWorkerProperties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IssueAnalysisHeartbeatServiceTest {

    @Mock
    private ScheduledExecutorService scheduler;

    @Mock
    private IssueAnalysisLifecycleService lifecycleService;

    @Mock
    private ScheduledFuture<?> scheduledFuture;

    private AiWorkerProperties properties;
    private IssueAnalysisHeartbeatService heartbeatService;

    private final UUID analysisId = UUID.randomUUID();
    private final UUID claimToken = UUID.randomUUID();

    private ClaimedIssueAnalysis claimedAnalysis;

    @BeforeEach
    void setUp() {
        properties = new AiWorkerProperties();
        properties.setHeartbeatInterval(Duration.ofSeconds(30));
        properties.setLeaseDuration(Duration.ofSeconds(120));

        heartbeatService = new IssueAnalysisHeartbeatService(
                scheduler,
                lifecycleService,
                properties);

        claimedAnalysis = new ClaimedIssueAnalysis(
                analysisId,
                claimToken,
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                null);
    }

    private void stubScheduleWithFixedDelay() {
        doReturn(scheduledFuture)
                .when(scheduler)
                .scheduleWithFixedDelay(
                        any(Runnable.class),
                        anyLong(),
                        anyLong(),
                        any(TimeUnit.class));
    }

    @Test
    void shouldScheduleHeartbeatUsingConfiguredInterval() {

        stubScheduleWithFixedDelay();

        ScheduledFuture<?> result = heartbeatService.start(claimedAnalysis);

        assertSame(scheduledFuture, result);

        verify(scheduler).scheduleWithFixedDelay(
                any(Runnable.class),
                eq(30_000L),
                eq(30_000L),
                eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void shouldRenewLeaseWithAnalysisIdAndClaimToken() {

        Runnable heartbeatTask = captureHeartbeatTask();

        heartbeatTask.run();

        verify(lifecycleService).renewLease(
                analysisId,
                claimToken);
    }

    @Test
    void shouldNotPropagateExceptionWhenLeaseRenewalFails() {

        doThrow(new IllegalStateException("Claim is no longer valid"))
                .when(lifecycleService)
                .renewLease(analysisId, claimToken);

        Runnable heartbeatTask = captureHeartbeatTask();

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                heartbeatTask::run);

        verify(lifecycleService).renewLease(
                analysisId,
                claimToken);
    }

    private Runnable captureHeartbeatTask() {

        stubScheduleWithFixedDelay();

        heartbeatService.start(claimedAnalysis);

        org.mockito.ArgumentCaptor<Runnable> taskCaptor = org.mockito.ArgumentCaptor.forClass(Runnable.class);

        verify(scheduler).scheduleWithFixedDelay(
                taskCaptor.capture(),
                eq(30_000L),
                eq(30_000L),
                eq(TimeUnit.MILLISECONDS));

        return taskCaptor.getValue();
    }
}