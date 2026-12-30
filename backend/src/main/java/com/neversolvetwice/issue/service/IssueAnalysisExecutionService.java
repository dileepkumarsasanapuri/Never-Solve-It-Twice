
package com.neversolvetwice.issue.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neversolvetwice.issue.ai.model.InvestigationEvidence;
import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.IssueAnalysisResult;
import com.neversolvetwice.issue.ai.model.IssueInvestigationReport;
import com.neversolvetwice.issue.ai.model.KnowledgeRetrievalMode;
import com.neversolvetwice.issue.ai.port.ChatModelPort;
import com.neversolvetwice.issue.ai.service.InvestigationEvidenceFactory;
import com.neversolvetwice.knowledge.dto.KnowledgeInvestigationSearchResult;
import com.neversolvetwice.knowledge.model.KnowledgeSearchMode;
import com.neversolvetwice.knowledge.service.KnowledgeRetrievalService;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

@Service
@ConditionalOnProperty(prefix = "ai.chat", name = "enabled", havingValue = "true")
public class IssueAnalysisExecutionService {

    private static final Logger log = LoggerFactory.getLogger(IssueAnalysisExecutionService.class);

    private static final String FAILURE_CODE = "AI_ANALYSIS_FAILED";

    private static final String FAILURE_MESSAGE = "AI analysis could not be completed. Please try again.";

    private static final int MAX_INVESTIGATION_RESULTS = 8;

    private final IssueAnalysisLifecycleService lifecycleService;
    private final IssueAnalysisHeartbeatService heartbeatService;
    private final ChatModelPort chatModelPort;
    private final KnowledgeRetrievalService knowledgeRetrievalService;
    private final InvestigationEvidenceFactory evidenceFactory;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;

    public IssueAnalysisExecutionService(
            IssueAnalysisLifecycleService lifecycleService,
            IssueAnalysisHeartbeatService heartbeatService,
            ChatModelPort chatModelPort,
            KnowledgeRetrievalService knowledgeRetrievalService,
            InvestigationEvidenceFactory evidenceFactory,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {

        this.lifecycleService = lifecycleService;
        this.heartbeatService = heartbeatService;
        this.chatModelPort = chatModelPort;
        this.knowledgeRetrievalService = knowledgeRetrievalService;
        this.evidenceFactory = evidenceFactory;
        this.objectMapper = objectMapper;
        this.meterRegistry = meterRegistry;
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

            failAnalysis(analysisId, claimToken, startedAtNanos, "none");

            return;
        }

        try {

            String serializedResult;
            String retrievalModeTag = "none";

            try {

                KnowledgeInvestigationSearchResult searchResult = knowledgeRetrievalService
                        .searchForInvestigationWithPreferredComponent(
                                claimedAnalysis.organizationId(),
                                claimedAnalysis.projectId(),
                                claimedAnalysis.requestedBy(),
                                buildInvestigationQuery(input),
                                null,
                                input.component(),
                                null,
                                MAX_INVESTIGATION_RESULTS);

                List<InvestigationEvidence> evidence = searchResult.results()
                        .stream()
                        .map(knowledge -> evidenceFactory.create(input, knowledge))
                        .toList();

                KnowledgeRetrievalMode retrievalMode = mapRetrievalMode(searchResult.mode());
                retrievalModeTag = retrievalMode.name().toLowerCase(java.util.Locale.ROOT);

                IssueAnalysisResult analysisResult = Objects.requireNonNull(
                        chatModelPort.analyze(input, evidence),
                        "AI analysis result must not be null");

                IssueInvestigationReport report = IssueInvestigationReport.create(
                        analysisResult,
                        retrievalMode,
                        evidence);

                serializedResult = objectMapper.writeValueAsString(report);

            } catch (Exception exception) {

                log.error(
                        "AI investigation failed. analysisId={}, durationMs={}",
                        analysisId,
                        elapsedMillis(startedAtNanos),
                        exception);

                failAnalysis(analysisId, claimToken, startedAtNanos, retrievalModeTag);

                return;
            }

            lifecycleService.complete(
                    analysisId,
                    claimToken,
                    serializedResult);

            recordAnalysisOutcome("completed", retrievalModeTag, startedAtNanos);

            log.info(
                    "AI investigation completed successfully. analysisId={}, durationMs={}",
                    analysisId,
                    elapsedMillis(startedAtNanos));

        } finally {

            heartbeat.cancel(false);
        }
    }

    private String buildInvestigationQuery(IssueAnalysisInput input) {

        StringBuilder query = new StringBuilder()
                .append("Title: ")
                .append(input.title())
                .append("\nDescription: ")
                .append(input.description());

        appendIfPresent(query, "Component", input.component());
        appendIfPresent(query, "Error signature", input.errorSignature());
        appendIfPresent(query, "Environment", input.environment());
        appendIfPresent(query, "Affected version", input.affectedVersion());

        return query.toString();
    }

    private void appendIfPresent(
            StringBuilder query,
            String label,
            String value) {

        if (value != null && !value.isBlank()) {
            query.append("\n")
                    .append(label)
                    .append(": ")
                    .append(value.trim());
        }
    }

    private KnowledgeRetrievalMode mapRetrievalMode(KnowledgeSearchMode mode) {

        return switch (Objects.requireNonNull(
                mode,
                "Knowledge search mode cannot be null")) {
            case HYBRID -> KnowledgeRetrievalMode.HYBRID;
            case LEXICAL -> KnowledgeRetrievalMode.LEXICAL;
        };
    }

    private void failAnalysis(
            UUID analysisId,
            UUID claimToken,
            long startedAtNanos,
            String retrievalModeTag) {

        lifecycleService.fail(
                analysisId,
                claimToken,
                FAILURE_CODE,
                FAILURE_MESSAGE);

        recordAnalysisOutcome("failed", retrievalModeTag, startedAtNanos);

        log.warn(
                "AI analysis marked as failed. analysisId={}, durationMs={}",
                analysisId,
                elapsedMillis(startedAtNanos));
    }

    private void recordAnalysisOutcome(
            String outcome,
            String retrievalMode,
            long startedAtNanos) {

        long elapsedNanos = Math.max(0L, System.nanoTime() - startedAtNanos);
        meterRegistry.timer("nst.ai.analysis.duration", "outcome", outcome)
                .record(elapsedNanos, java.util.concurrent.TimeUnit.NANOSECONDS);
        meterRegistry.counter(
                "nst.ai.analysis.outcomes",
                "outcome", outcome,
                "retrieval_mode", retrievalMode)
                .increment();
    }

    private long elapsedMillis(long startedAtNanos) {

        return (System.nanoTime() - startedAtNanos) / 1_000_000;
    }
}
