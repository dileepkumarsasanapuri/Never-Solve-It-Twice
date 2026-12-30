
package com.neversolvetwice.knowledge.worker;

import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ScheduledFuture;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import com.neversolvetwice.common.filter.CorrelationIdFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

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

@Component
@ConditionalOnExpression("${knowledge.worker.enabled:false} && ${ai.embedding.enabled:false}")
public class KnowledgeIndexingWorker {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeIndexingWorker.class);

    private static final String SUBMISSION_FAILURE = "WORKER_SUBMISSION_FAILED";

    private final OutboxEventClaimService claimService;
    private final KnowledgeIndexingPreparationService preparationService;
    private final KnowledgeIndexingFinalizationService finalizationService;
    private final OutboxEventFailureService failureService;
    private final OutboxEventHeartbeatService heartbeatService;
    private final EmbeddingPort embeddingPort;
    private final TaskExecutor taskExecutor;
    private final KnowledgeWorkerProperties properties;
    private final Semaphore concurrencySlots;
    private final MeterRegistry meterRegistry;

    public KnowledgeIndexingWorker(
            OutboxEventClaimService claimService,
            KnowledgeIndexingPreparationService preparationService,
            KnowledgeIndexingFinalizationService finalizationService,
            OutboxEventFailureService failureService,
            OutboxEventHeartbeatService heartbeatService,
            EmbeddingPort embeddingPort,
            @Qualifier("knowledgeTaskExecutor") TaskExecutor taskExecutor,
            KnowledgeWorkerProperties properties,
            MeterRegistry meterRegistry) {

        this.claimService = claimService;
        this.preparationService = preparationService;
        this.finalizationService = finalizationService;
        this.failureService = failureService;
        this.heartbeatService = heartbeatService;
        this.embeddingPort = embeddingPort;
        this.taskExecutor = taskExecutor;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        this.concurrencySlots = new Semaphore(properties.getConcurrency());
    }

    @Scheduled(fixedDelayString = "${knowledge.worker.poll-interval:1000ms}")
    public void poll() {
        pollOnce();
    }

    void pollOnce() {

        if (!concurrencySlots.tryAcquire()) {
            return;
        }

        Optional<ClaimedOutboxEvent> claimedOptional;

        try {
            claimedOptional = claimService.claimNextForWorker(
                    properties.getLeaseDuration());

        } catch (RuntimeException exception) {

            concurrencySlots.release();
            meterRegistry.counter("nst.knowledge.indexing.claim.failures").increment();

            log.error(
                    "Failed to claim a knowledge indexing event.",
                    exception);

            return;
        }

        if (claimedOptional.isEmpty()) {
            concurrencySlots.release();
            return;
        }

        ClaimedOutboxEvent claimedEvent = claimedOptional.get();

        try {
            taskExecutor.execute(
                    () -> processClaimedEvent(claimedEvent));

        } catch (TaskRejectedException exception) {

            meterRegistry.counter("nst.knowledge.indexing.rejected").increment();

            log.error(
                    "Knowledge indexing task was rejected. eventId={}",
                    claimedEvent.eventId(),
                    exception);

            handleFailureSafely(
                    claimedEvent,
                    SUBMISSION_FAILURE);

            concurrencySlots.release();

        } catch (RuntimeException exception) {

            log.error(
                    "Failed to submit knowledge indexing task. eventId={}",
                    claimedEvent.eventId(),
                    exception);

            handleFailureSafely(
                    claimedEvent,
                    SUBMISSION_FAILURE);

            concurrencySlots.release();
        }
    }

    private void processClaimedEvent(
            ClaimedOutboxEvent claimedEvent) {

        long startedAtNanos = System.nanoTime();
        ScheduledFuture<?> heartbeat = null;
        MDC.put(CorrelationIdFilter.MDC_KEY, "index-" + claimedEvent.eventId());

        try {

            heartbeat = heartbeatService.start(claimedEvent);

            Optional<KnowledgeIndexingTask> taskOptional = preparationService.prepare(claimedEvent);

            if (taskOptional.isEmpty()) {
                recordIndexingOutcome("skipped", startedAtNanos);
                log.debug(
                        "Skipping obsolete knowledge indexing event. eventId={}",
                        claimedEvent.eventId());
                return;
            }

            KnowledgeIndexingTask task = taskOptional.get();

            String actualModelId = embeddingPort.providerName()
                    + ":"
                    + embeddingPort.modelName();

            if (!task.embeddingModelId().equals(actualModelId)) {
                throw new IllegalStateException(
                        "Embedding provider or model does not match "
                                + "the claimed indexing event.");
            }

            EmbeddingResult embedding = embeddingPort.embedDocument(task.document());

            boolean indexed = finalizationService.finalizeIndexing(
                    task,
                    embedding);

            if (indexed) {
                recordIndexingOutcome("indexed", startedAtNanos);
                log.info(
                        "Knowledge learning indexed successfully. "
                                + "learningId={}, revision={}",
                        task.learningId(),
                        task.revision());
            } else {
                recordIndexingOutcome("skipped", startedAtNanos);
                log.debug(
                        "Knowledge indexing completed without writing "
                                + "an obsolete revision. learningId={}, revision={}",
                        task.learningId(),
                        task.revision());
            }

        } catch (RuntimeException exception) {

            recordIndexingOutcome("failed", startedAtNanos);

            log.error(
                    "Knowledge indexing failed. eventId={}",
                    claimedEvent.eventId(),
                    exception);

            handleFailureSafely(
                    claimedEvent,
                    errorCategory(exception));

        } finally {

            if (heartbeat != null) {
                heartbeat.cancel(false);
            }

            MDC.remove(CorrelationIdFilter.MDC_KEY);
            concurrencySlots.release();
        }
    }

    private void recordIndexingOutcome(String outcome, long startedAtNanos) {
        long elapsedNanos = Math.max(0L, System.nanoTime() - startedAtNanos);
        meterRegistry.timer("nst.knowledge.indexing.duration", "outcome", outcome)
                .record(elapsedNanos, java.util.concurrent.TimeUnit.NANOSECONDS);
        meterRegistry.counter("nst.knowledge.indexing.outcomes", "outcome", outcome)
                .increment();
    }

    private void handleFailureSafely(
            ClaimedOutboxEvent claimedEvent,
            String errorCategory) {

        try {
            failureService.handleFailure(
                    claimedEvent,
                    errorCategory);

        } catch (RuntimeException exception) {

            meterRegistry.counter("nst.knowledge.indexing.failure_persist_errors").increment();

            log.error(
                    "Could not persist knowledge indexing failure. "
                            + "eventId={}, category={}",
                    claimedEvent.eventId(),
                    errorCategory,
                    exception);
        }
    }

    private String errorCategory(RuntimeException exception) {

        String category = exception.getClass().getSimpleName();

        if (category == null || category.isBlank()) {
            return "KNOWLEDGE_INDEXING_FAILED";
        }

        return category.length() > 100
                ? category.substring(0, 100)
                : category;
    }
}
