
package com.neversolvetwice.knowledge.worker;

import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskExecutor;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.neversolvetwice.knowledge.config.KnowledgeWorkerProperties;
import com.neversolvetwice.knowledge.entity.ClaimedOutboxEvent;
import com.neversolvetwice.knowledge.entity.KnowledgeIndexingTask;
import com.neversolvetwice.knowledge.model.EmbeddingResult;
import com.neversolvetwice.knowledge.port.EmbeddingPort;
import com.neversolvetwice.knowledge.service.KnowledgeIndexingFinalizationService;
import com.neversolvetwice.knowledge.service.KnowledgeIndexingPreparationService;
import com.neversolvetwice.knowledge.service.OutboxEventClaimService;
import com.neversolvetwice.knowledge.service.OutboxEventFailureService;
import com.neversolvetwice.knowledge.service.OutboxEventHeartbeatService;

@ExtendWith(MockitoExtension.class)
class KnowledgeIndexingWorkerTest {

    @Mock
    private OutboxEventClaimService claimService;

    @Mock
    private KnowledgeIndexingPreparationService preparationService;

    @Mock
    private KnowledgeIndexingFinalizationService finalizationService;

    @Mock
    private OutboxEventFailureService failureService;

    @Mock
    private OutboxEventHeartbeatService heartbeatService;

    @Mock
    private EmbeddingPort embeddingPort;

    @Mock
    private KnowledgeWorkerProperties properties;

    @Mock
    private ScheduledFuture<?> heartbeat;

    private KnowledgeIndexingWorker worker;

    private final UUID eventId = UUID.randomUUID();
    private final UUID learningId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();

    private final String leaseOwner = UUID.randomUUID().toString();
    private final String modelId = "test-provider:test-model";

    private ClaimedOutboxEvent claimedEvent;
    private KnowledgeIndexingTask task;
    private EmbeddingResult embedding;

    @BeforeEach
    void setUp() {

        when(properties.getConcurrency()).thenReturn(2);
        when(properties.getLeaseDuration())
                .thenReturn(Duration.ofSeconds(120));

        TaskExecutor directExecutor = Runnable::run;

        worker = new KnowledgeIndexingWorker(
                claimService,
                preparationService,
                finalizationService,
                failureService,
                heartbeatService,
                embeddingPort,
                directExecutor,
                properties,
                new SimpleMeterRegistry());

        claimedEvent = new ClaimedOutboxEvent(
                eventId,
                leaseOwner);

        task = new KnowledgeIndexingTask(
                eventId,
                leaseOwner,
                learningId,
                organizationId,
                projectId,
                1,
                modelId,
                "Learning document",
                "a".repeat(64));

        embedding = new EmbeddingResult(
                List.of(0.1, 0.2, 0.3));
    }

    @Test
    void shouldDoNothingWhenNoEventIsAvailable() {

        when(claimService.claimNextForWorker(
                Duration.ofSeconds(120)))
                .thenReturn(Optional.empty());

        worker.pollOnce();

        verifyNoInteractions(
                preparationService,
                finalizationService,
                embeddingPort,
                heartbeatService,
                failureService);
    }

    @Test
    void shouldPrepareEmbedAndFinalizeClaimedEvent() {

        when(claimService.claimNextForWorker(
                Duration.ofSeconds(120)))
                .thenReturn(Optional.of(claimedEvent));

        doReturn(heartbeat)
                .when(heartbeatService)
                .start(claimedEvent);

        when(preparationService.prepare(claimedEvent))
                .thenReturn(Optional.of(task));

        when(embeddingPort.providerName())
                .thenReturn("test-provider");

        when(embeddingPort.modelName())
                .thenReturn("test-model");

        when(embeddingPort.embedDocument(task.document()))
                .thenReturn(embedding);

        when(finalizationService.finalizeIndexing(task, embedding))
                .thenReturn(true);

        worker.pollOnce();

        verify(heartbeatService).start(claimedEvent);
        verify(preparationService).prepare(claimedEvent);
        verify(embeddingPort).embedDocument(task.document());
        verify(finalizationService)
                .finalizeIndexing(task, embedding);
        verify(failureService, never())
                .handleFailure(any(), anyString());

        verify(heartbeat).cancel(false);
    }

    @Test
    void shouldSkipObsoleteEventWithoutGeneratingEmbedding() {

        when(claimService.claimNextForWorker(
                Duration.ofSeconds(120)))
                .thenReturn(Optional.of(claimedEvent));

        doReturn(heartbeat)
                .when(heartbeatService)
                .start(claimedEvent);

        when(preparationService.prepare(claimedEvent))
                .thenReturn(Optional.empty());

        worker.pollOnce();

        verify(preparationService).prepare(claimedEvent);
        verifyNoInteractions(embeddingPort);
        verifyNoInteractions(finalizationService);
        verifyNoInteractions(failureService);

        verify(heartbeat).cancel(false);
    }

    @Test
    void shouldDelegateEmbeddingFailureToFailureService() {

        when(claimService.claimNextForWorker(
                Duration.ofSeconds(120)))
                .thenReturn(Optional.of(claimedEvent));

        doReturn(heartbeat)
                .when(heartbeatService)
                .start(claimedEvent);

        when(preparationService.prepare(claimedEvent))
                .thenReturn(Optional.of(task));

        when(embeddingPort.providerName())
                .thenReturn("test-provider");

        when(embeddingPort.modelName())
                .thenReturn("test-model");

        when(embeddingPort.embedDocument(task.document()))
                .thenThrow(new IllegalStateException(
                        "Embedding provider unavailable"));

        worker.pollOnce();

        verify(failureService).handleFailure(
                claimedEvent,
                "IllegalStateException");

        verifyNoInteractions(finalizationService);
        verify(heartbeat).cancel(false);
    }
}
