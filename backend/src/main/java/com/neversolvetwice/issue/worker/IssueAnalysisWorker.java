
package com.neversolvetwice.issue.worker;

import com.neversolvetwice.issue.ai.port.ChatModelPort;
import com.neversolvetwice.issue.service.ClaimedIssueAnalysis;
import com.neversolvetwice.issue.service.IssueAnalysisExecutionService;
import com.neversolvetwice.issue.service.IssueAnalysisLifecycleService;
import com.neversolvetwice.issue.worker.config.AiWorkerProperties;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import com.neversolvetwice.common.filter.CorrelationIdFilter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.Semaphore;

@Component
@ConditionalOnProperty(prefix = "ai.worker", name = "enabled", havingValue = "true")
@ConditionalOnProperty(prefix = "ai.chat", name = "enabled", havingValue = "true")
public class IssueAnalysisWorker {

    private static final Logger log = LoggerFactory.getLogger(IssueAnalysisWorker.class);

    private static final String SUBMISSION_FAILURE_CODE = "WORKER_SUBMISSION_FAILED";

    private static final String SUBMISSION_FAILURE_MESSAGE = "Analysis could not be submitted for background processing.";

    private final IssueAnalysisLifecycleService lifecycleService;
    private final IssueAnalysisExecutionService executionService;
    private final ChatModelPort chatModelPort;
    private final TaskExecutor taskExecutor;
    private final Semaphore executionSlots;
    private final MeterRegistry meterRegistry;

    public IssueAnalysisWorker(
            IssueAnalysisLifecycleService lifecycleService,
            IssueAnalysisExecutionService executionService,
            ChatModelPort chatModelPort,
            @Qualifier("issueAnalysisTaskExecutor") TaskExecutor taskExecutor,
            AiWorkerProperties properties,
            MeterRegistry meterRegistry) {

        this.lifecycleService = lifecycleService;
        this.executionService = executionService;
        this.chatModelPort = chatModelPort;
        this.taskExecutor = taskExecutor;
        this.meterRegistry = meterRegistry;

        this.executionSlots = new Semaphore(properties.getConcurrency());
    }

    @Scheduled(fixedDelayString = "${ai.worker.poll-interval:1000}")
    public void poll() {
        pollOnce();
    }

    /**
     * Attempts to claim and submit one queued analysis.
     */
    public void pollOnce() {

        // Do not claim work unless an execution slot is available.
        if (!executionSlots.tryAcquire()) {
            return;
        }

        Optional<ClaimedIssueAnalysis> claimedAnalysis;

        try {

            claimedAnalysis = lifecycleService.claimNext(
                    chatModelPort.providerName(),
                    chatModelPort.modelName());

        } catch (RuntimeException exception) {

            executionSlots.release();
            meterRegistry.counter("nst.ai.worker.claim.failures").increment();

            log.error(
                    "Failed to claim the next queued analysis.",
                    exception);

            return;
        }

        if (claimedAnalysis.isEmpty()) {

            executionSlots.release();

            return;
        }

        ClaimedIssueAnalysis claimed = claimedAnalysis.get();

        try {

            taskExecutor.execute(() -> {
                MDC.put(CorrelationIdFilter.MDC_KEY, "analysis-" + claimed.analysisId());

                try {

                    executionService.execute(claimed);

                } catch (RuntimeException exception) {

                    log.error(
                            "Background execution failed for analysis {}.",
                            claimed.analysisId(),
                            exception);

                } finally {

                    MDC.remove(CorrelationIdFilter.MDC_KEY);
                    executionSlots.release();
                }
            });

            log.info(
                    "Analysis submitted for background execution. analysisId={}",
                    claimed.analysisId());

        } catch (TaskRejectedException exception) {

            meterRegistry.counter("nst.ai.worker.rejected").increment();

            try {

                lifecycleService.fail(
                        claimed.analysisId(),
                        claimed.claimToken(),
                        SUBMISSION_FAILURE_CODE,
                        SUBMISSION_FAILURE_MESSAGE);

            } catch (RuntimeException failureException) {

                log.error(
                        "Executor rejected analysis {}, and failure status "
                                + "could not be persisted.",
                        claimed.analysisId(),
                        failureException);

            } finally {

                executionSlots.release();
            }

            log.error(
                    "Executor rejected analysis {}.",
                    claimed.analysisId(),
                    exception);
        }
    }
}
