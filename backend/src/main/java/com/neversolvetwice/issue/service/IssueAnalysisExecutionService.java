package com.neversolvetwice.issue.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.IssueAnalysisResult;
import com.neversolvetwice.issue.ai.port.ChatModelPort;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

@Service
@ConditionalOnProperty(prefix = "ai.chat", name = "enabled", havingValue = "true")
public class IssueAnalysisExecutionService {

    private static final Logger log = LoggerFactory.getLogger(IssueAnalysisExecutionService.class);

    private static final String FAILURE_CODE = "AI_ANALYSIS_FAILED";

    private static final String FAILURE_MESSAGE = "AI analysis could not be completed. Please try again.";

    private final IssueAnalysisLifecycleService lifecycleService;
    private final IssueAnalysisHeartbeatService heartbeatService;
    private final ChatModelPort chatModelPort;
    private final ObjectMapper objectMapper;

    public IssueAnalysisExecutionService(
            IssueAnalysisLifecycleService lifecycleService,
            IssueAnalysisHeartbeatService heartbeatService,
            ChatModelPort chatModelPort,
            ObjectMapper objectMapper) {

        this.lifecycleService = lifecycleService;
        this.heartbeatService = heartbeatService;
        this.chatModelPort = chatModelPort;
        this.objectMapper = objectMapper;
    }

    /**
     * Direct execution: claims a specific queued analysis first.
     */
    public void execute(UUID analysisId) {

        ClaimedIssueAnalysis claimedAnalysis = lifecycleService.claimById(
                analysisId,
                chatModelPort.providerName(),
                chatModelPort.modelName());

        execute(claimedAnalysis);
    }

    /**
     * Worker execution: processes an analysis already claimed by a worker.
     */
    public void execute(ClaimedIssueAnalysis claimedAnalysis) {

        Objects.requireNonNull(
                claimedAnalysis,
                "Claimed analysis is required");

        UUID analysisId = claimedAnalysis.analysisId();
        UUID claimToken = claimedAnalysis.claimToken();
        IssueAnalysisInput input = claimedAnalysis.input();

        long startedAtNanos = System.nanoTime();

        log.info(
                "Starting AI analysis execution. analysisId={}",
                analysisId);

        ScheduledFuture<?> heartbeat;

        try {

            heartbeat = Objects.requireNonNull(
                    heartbeatService.start(claimedAnalysis),
                    "Heartbeat task must not be null");

        } catch (RuntimeException exception) {

            log.error(
                    "Could not start heartbeat for analysis {}.",
                    analysisId,
                    exception);

            failAnalysis(analysisId, claimToken, startedAtNanos);

            return;
        }

        try {

            String serializedResult;

            try {

                IssueAnalysisResult result = Objects.requireNonNull(
                        chatModelPort.analyze(input),
                        "AI analysis result must not be null");

                serializedResult = objectMapper.writeValueAsString(result);

            } catch (Exception exception) {

                log.error(
                        "AI analysis failed. analysisId={}, durationMs={}",
                        analysisId,
                        elapsedMillis(startedAtNanos),
                        exception);

                failAnalysis(analysisId, claimToken, startedAtNanos);

                return;
            }

            lifecycleService.complete(
                    analysisId,
                    claimToken,
                    serializedResult);

            log.info(
                    "AI analysis completed successfully. analysisId={}, durationMs={}",
                    analysisId,
                    elapsedMillis(startedAtNanos));

        } finally {

            heartbeat.cancel(false);
        }
    }

    private void failAnalysis(
            UUID analysisId,
            UUID claimToken,
            long startedAtNanos) {

        lifecycleService.fail(
                analysisId,
                claimToken,
                FAILURE_CODE,
                FAILURE_MESSAGE);

        log.warn(
                "AI analysis marked as failed. analysisId={}, durationMs={}",
                analysisId,
                elapsedMillis(startedAtNanos));
    }

    private long elapsedMillis(long startedAtNanos) {

        return (System.nanoTime() - startedAtNanos) / 1_000_000;
    }
}