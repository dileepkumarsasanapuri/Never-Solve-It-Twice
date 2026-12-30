package com.neversolvetwice.issue.worker;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.port.ChatModelPort;
import com.neversolvetwice.issue.service.ClaimedIssueAnalysis;
import com.neversolvetwice.issue.service.IssueAnalysisExecutionService;
import com.neversolvetwice.issue.service.IssueAnalysisLifecycleService;
import com.neversolvetwice.issue.worker.config.AiWorkerProperties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IssueAnalysisWorkerTest {

    @Mock
    private IssueAnalysisLifecycleService lifecycleService;

    @Mock
    private IssueAnalysisExecutionService executionService;

    @Mock
    private ChatModelPort chatModelPort;

    @Mock
    private TaskExecutor taskExecutor;

    private AiWorkerProperties properties;

    private IssueAnalysisWorker worker;

    private final UUID analysisId = UUID.randomUUID();

    private final UUID claimToken = UUID.randomUUID();

    private final IssueAnalysisInput input = mock(IssueAnalysisInput.class);

    private final ClaimedIssueAnalysis claimedAnalysis = new ClaimedIssueAnalysis(
            analysisId,
            claimToken,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            input);

    @BeforeEach
    void setUp() {

        properties = new AiWorkerProperties();
        properties.setConcurrency(1);

        worker = new IssueAnalysisWorker(
                lifecycleService,
                executionService,
                chatModelPort,
                taskExecutor,
                properties,
                new SimpleMeterRegistry());

        when(chatModelPort.providerName()).thenReturn("groq");
        when(chatModelPort.modelName()).thenReturn("test-model");
    }

    @Test
    void shouldClaimAndSubmitQueuedAnalysis() {

        AtomicReference<Runnable> submittedTask = new AtomicReference<>();

        when(lifecycleService.claimNext("groq", "test-model"))
                .thenReturn(Optional.of(claimedAnalysis));

        doAnswer(invocation -> {
            submittedTask.set(invocation.getArgument(0));
            return null;
        }).when(taskExecutor).execute(any(Runnable.class));

        worker.pollOnce();

        verify(lifecycleService).claimNext("groq", "test-model");
        verify(taskExecutor).execute(any(Runnable.class));
        verifyNoInteractions(executionService);

        submittedTask.get().run();

        verify(executionService).execute(claimedAnalysis);
    }

    @Test
    void shouldNotSubmitWhenNoQueuedAnalysisExists() {

        when(lifecycleService.claimNext("groq", "test-model"))
                .thenReturn(Optional.empty());

        worker.pollOnce();

        verify(lifecycleService).claimNext("groq", "test-model");
        verifyNoInteractions(taskExecutor);
        verifyNoInteractions(executionService);
    }

    @Test
    void shouldNotClaimAnotherAnalysisWhenExecutionSlotIsOccupied() {

        AtomicReference<Runnable> submittedTask = new AtomicReference<>();

        when(lifecycleService.claimNext("groq", "test-model"))
                .thenReturn(Optional.of(claimedAnalysis));

        doAnswer(invocation -> {
            submittedTask.set(invocation.getArgument(0));
            return null;
        }).when(taskExecutor).execute(any(Runnable.class));

        worker.pollOnce();
        worker.pollOnce();

        verify(lifecycleService, times(1))
                .claimNext("groq", "test-model");

        submittedTask.get().run();

        when(lifecycleService.claimNext("groq", "test-model"))
                .thenReturn(Optional.empty());

        worker.pollOnce();

        verify(lifecycleService, times(2))
                .claimNext("groq", "test-model");
    }

    @Test
    void shouldReleaseExecutionSlotWhenClaimFails() {

        when(lifecycleService.claimNext("groq", "test-model"))
                .thenThrow(new IllegalStateException("Database unavailable"));

        worker.pollOnce();
        worker.pollOnce();

        verify(lifecycleService, times(2))
                .claimNext("groq", "test-model");

        verifyNoInteractions(taskExecutor);
    }

    @Test
    void shouldMarkAnalysisFailedWhenExecutorRejectsTask() {

        when(lifecycleService.claimNext("groq", "test-model"))
                .thenReturn(Optional.of(claimedAnalysis))
                .thenReturn(Optional.empty());

        doThrow(new TaskRejectedException("Executor is shutting down"))
                .when(taskExecutor)
                .execute(any(Runnable.class));

        worker.pollOnce();

        verify(lifecycleService).fail(
                analysisId,
                claimToken,
                "WORKER_SUBMISSION_FAILED",
                "Analysis could not be submitted for background processing.");

        worker.pollOnce();

        verify(lifecycleService, times(2))
                .claimNext("groq", "test-model");
    }

    @Test
    void shouldReleaseExecutionSlotWhenExecutionThrowsUnexpectedException() {

        AtomicReference<Runnable> submittedTask = new AtomicReference<>();

        when(lifecycleService.claimNext("groq", "test-model"))
                .thenReturn(Optional.of(claimedAnalysis))
                .thenReturn(Optional.empty());

        doAnswer(invocation -> {
            submittedTask.set(invocation.getArgument(0));
            return null;
        }).when(taskExecutor).execute(any(Runnable.class));

        doThrow(new IllegalStateException("Unexpected execution failure"))
                .when(executionService)
                .execute(claimedAnalysis);

        worker.pollOnce();

        submittedTask.get().run();

        worker.pollOnce();

        verify(executionService).execute(claimedAnalysis);
        verify(lifecycleService, times(2))
                .claimNext("groq", "test-model");
    }

    @Test
    void shouldReleaseExecutionSlotWhenFailureHandlingThrows() {

        when(lifecycleService.claimNext("groq", "test-model"))
                .thenReturn(Optional.of(claimedAnalysis))
                .thenReturn(Optional.empty());

        doThrow(new TaskRejectedException("Executor is shutting down"))
                .when(taskExecutor)
                .execute(any(Runnable.class));

        doThrow(new IllegalStateException("Could not persist failure"))
                .when(lifecycleService)
                .fail(
                        analysisId,
                        claimToken,
                        "WORKER_SUBMISSION_FAILED",
                        "Analysis could not be submitted for background processing.");

        worker.pollOnce();

        worker.pollOnce();

        verify(lifecycleService, times(2))
                .claimNext("groq", "test-model");
    }
}