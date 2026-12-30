package com.neversolvetwice.issue.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neversolvetwice.issue.ai.model.InvestigationEvidence;
import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.IssueAnalysisResult;
import com.neversolvetwice.issue.ai.model.IssueInvestigationReport;
import com.neversolvetwice.issue.ai.model.KnowledgeApplicability;
import com.neversolvetwice.issue.ai.model.KnowledgeRetrievalMode;
import com.neversolvetwice.issue.ai.port.ChatModelPort;
import com.neversolvetwice.issue.ai.service.InvestigationEvidenceFactory;
import com.neversolvetwice.knowledge.dto.KnowledgeInvestigationSearchResult;
import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;
import com.neversolvetwice.knowledge.model.KnowledgeSearchMode;
import com.neversolvetwice.knowledge.service.KnowledgeRetrievalService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.concurrent.RejectedExecutionException;

@ExtendWith(MockitoExtension.class)
class IssueAnalysisExecutionServiceTest {

        @Mock
        private IssueAnalysisLifecycleService lifecycleService;

        @Mock
        private ChatModelPort chatModelPort;

        @Mock
        private IssueAnalysisHeartbeatService heartbeatService;

        @Mock
        private KnowledgeRetrievalService knowledgeRetrievalService;

        @Mock
        private InvestigationEvidenceFactory evidenceFactory;

        @Mock
        private ScheduledFuture<?> heartbeatFuture;

        private ObjectMapper objectMapper;

        private IssueAnalysisExecutionService executionService;

        private final UUID analysisId = UUID.randomUUID();

        private final IssueAnalysisInput input = new IssueAnalysisInput(
                        "Incorrect premium calculation",
                        "Premium is calculated incorrectly during renewal.",
                        "Policy",
                        "PREMIUM_CALC_ERROR",
                        "Production",
                        "2.1");

        private final IssueAnalysisResult result = new IssueAnalysisResult(
                        "Premium calculation issue",
                        "Incorrect renewal calculation logic",
                        List.of("Incorrect calculation path"),
                        List.of("Inspect renewal calculation"),
                        List.of("Correct the calculation logic"),
                        0.92);

        @BeforeEach
        void setUp() {
                objectMapper = new ObjectMapper();

                doReturn(heartbeatFuture)
                                .when(heartbeatService)
                                .start(any(ClaimedIssueAnalysis.class));

                lenient().when(knowledgeRetrievalService.searchForInvestigationWithPreferredComponent(
                                any(UUID.class),
                                any(UUID.class),
                                any(UUID.class),
                                anyString(),
                                any(),
                                any(),
                                any(),
                                eq(8)))
                                .thenReturn(new KnowledgeInvestigationSearchResult(
                                                List.of(),
                                                KnowledgeSearchMode.LEXICAL));

                executionService = new IssueAnalysisExecutionService(
                                lifecycleService,
                                heartbeatService,
                                chatModelPort,
                                knowledgeRetrievalService,
                                evidenceFactory,
                                objectMapper,
                                new SimpleMeterRegistry());
        }

        private void stubProviderMetadata() {
                when(chatModelPort.providerName()).thenReturn("test-provider");
                when(chatModelPort.modelName()).thenReturn("test-model");
        }

        private ClaimedIssueAnalysis createClaimedAnalysis() {
                return new ClaimedIssueAnalysis(
                                analysisId,
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                input);
        }

        @Test
        void shouldRetrieveKnowledgeAndPersistHybridInvestigationReport() throws Exception {

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                KnowledgeSearchResult knowledge = new KnowledgeSearchResult(
                                UUID.randomUUID(),
                                2,
                                "Renewal premium is calculated incorrectly.",
                                "Previous premium is added to the revised premium.",
                                "Policy",
                                "Renewal calculation reuses the previous premium.",
                                "Recalculate the premium using current policy terms.",
                                "Applies to renewal processing.",
                                List.of("2.1"),
                                "Verified by regression tests.",
                                "Does not apply to initial policy creation.",
                                "Revert the renewal calculation change if validation fails.",
                                List.of("renewal", "premium"),
                                Instant.parse("2026-12-27T10:00:00Z"));

                InvestigationEvidence evidence = new InvestigationEvidence(
                                knowledge.id(),
                                2,
                                KnowledgeApplicability.SUPPORTING,
                                "The component and affected version match the issue.",
                                knowledge.problem(),
                                knowledge.symptoms(),
                                knowledge.component(),
                                knowledge.rootCause(),
                                knowledge.resolutionSteps(),
                                knowledge.preconditions(),
                                knowledge.affectedVersions(),
                                knowledge.verification(),
                                knowledge.limitations(),
                                knowledge.rollback(),
                                knowledge.tags());

                when(knowledgeRetrievalService.searchForInvestigationWithPreferredComponent(
                                eq(claimed.organizationId()),
                                eq(claimed.projectId()),
                                eq(claimed.requestedBy()),
                                anyString(),
                                isNull(),
                                eq(input.component()),
                                isNull(),
                                eq(8)))
                                .thenReturn(new KnowledgeInvestigationSearchResult(
                                                List.of(knowledge),
                                                KnowledgeSearchMode.HYBRID));

                when(evidenceFactory.create(input, knowledge))
                                .thenReturn(evidence);

                when(chatModelPort.analyze(input, List.of(evidence)))
                                .thenReturn(result);

                executionService.execute(claimed);

                IssueInvestigationReport expectedReport = IssueInvestigationReport.create(
                                result,
                                KnowledgeRetrievalMode.HYBRID,
                                List.of(evidence));

                String expectedJson = objectMapper.writeValueAsString(expectedReport);

                verify(knowledgeRetrievalService).searchForInvestigationWithPreferredComponent(
                                eq(claimed.organizationId()),
                                eq(claimed.projectId()),
                                eq(claimed.requestedBy()),
                                contains(input.title()),
                                isNull(),
                                eq(input.component()),
                                isNull(),
                                eq(8));

                verify(evidenceFactory).create(input, knowledge);

                verify(chatModelPort).analyze(input, List.of(evidence));

                verify(lifecycleService).complete(
                                analysisId,
                                claimed.claimToken(),
                                expectedJson);

                verify(lifecycleService, never()).fail(
                                any(),
                                any(),
                                anyString(),
                                anyString());

                verify(heartbeatFuture).cancel(false);
        }

        @Test
        void shouldMarkAnalysisFailedWhenKnowledgeRetrievalThrows() {

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(knowledgeRetrievalService.searchForInvestigationWithPreferredComponent(
                                any(UUID.class),
                                any(UUID.class),
                                any(UUID.class),
                                anyString(),
                                any(),
                                any(),
                                any(),
                                eq(8)))
                                .thenThrow(new RuntimeException("Knowledge retrieval unavailable"));

                assertDoesNotThrow(() -> executionService.execute(claimed));

                verify(lifecycleService).fail(
                                analysisId,
                                claimed.claimToken(),
                                "AI_ANALYSIS_FAILED",
                                "AI analysis could not be completed. Please try again.");

                verifyNoInteractions(evidenceFactory);
                verifyNoInteractions(chatModelPort);

                verify(lifecycleService, never()).complete(
                                any(),
                                any(),
                                anyString());

                verify(heartbeatFuture).cancel(false);
        }

        @Test
        void shouldExecuteAnalysisSuccessfully() throws Exception {

                stubProviderMetadata();

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model"))
                                .thenReturn(claimed);

                when(chatModelPort.analyze(input, List.of())).thenReturn(result);

                executionService.execute(analysisId);

                IssueInvestigationReport expectedReport =
                                IssueInvestigationReport.create(
                                                result,
                                                KnowledgeRetrievalMode.LEXICAL,
                                                List.of());

                String expectedJson = objectMapper.writeValueAsString(expectedReport);

                verify(lifecycleService).claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                verify(chatModelPort).analyze(input, List.of());

                verify(lifecycleService).complete(
                                analysisId,
                                claimed.claimToken(),
                                expectedJson);

                verify(lifecycleService, never()).fail(
                                any(),
                                any(),
                                anyString(),
                                anyString());
        }

        @Test
        void shouldMarkAnalysisFailedWhenProviderThrowsException() {

                stubProviderMetadata();

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model"))
                                .thenReturn(claimed);

                when(chatModelPort.analyze(input, List.of()))
                                .thenThrow(new RuntimeException("Provider unavailable"));

                assertDoesNotThrow(
                                () -> executionService.execute(analysisId));

                verify(lifecycleService).fail(
                                analysisId,
                                claimed.claimToken(),
                                "AI_ANALYSIS_FAILED",
                                "AI analysis could not be completed. Please try again.");

                verify(lifecycleService, never()).complete(
                                any(),
                                any(),
                                anyString());
        }

        @Test
        void shouldMarkAnalysisFailedWhenProviderReturnsInvalidAnalysis() {

                stubProviderMetadata();

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model"))
                                .thenReturn(claimed);

                when(chatModelPort.analyze(input, List.of()))
                                .thenThrow(new IllegalArgumentException(
                                                "Summary must contain meaningful text."));

                assertDoesNotThrow(
                                () -> executionService.execute(analysisId));

                verify(lifecycleService).fail(
                                analysisId,
                                claimed.claimToken(),
                                "AI_ANALYSIS_FAILED",
                                "AI analysis could not be completed. Please try again.");

                verify(lifecycleService, never()).complete(
                                any(),
                                any(),
                                anyString());
        }

        @Test
        void shouldMarkAnalysisFailedWhenProviderReturnsNull() {

                stubProviderMetadata();

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model"))
                                .thenReturn(claimed);

                when(chatModelPort.analyze(input, List.of())).thenReturn(null);

                assertDoesNotThrow(
                                () -> executionService.execute(analysisId));

                verify(lifecycleService).fail(
                                analysisId,
                                claimed.claimToken(),
                                "AI_ANALYSIS_FAILED",
                                "AI analysis could not be completed. Please try again.");

                verify(lifecycleService, never()).complete(
                                any(),
                                any(),
                                anyString());
        }

        @Test
        void shouldPropagateDatabaseFailureWhenCompletingAnalysis() {

                stubProviderMetadata();

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model"))
                                .thenReturn(claimed);

                when(chatModelPort.analyze(input, List.of())).thenReturn(result);

                doThrow(new RuntimeException("Database unavailable"))
                                .when(lifecycleService)
                                .complete(eq(analysisId), eq(claimed.claimToken()), anyString());

                RuntimeException exception = assertThrows(
                                RuntimeException.class,
                                () -> executionService.execute(analysisId));

                assertEquals("Database unavailable", exception.getMessage());

                verify(lifecycleService, never()).fail(
                                any(),
                                any(),
                                anyString(),
                                anyString());
        }

        @Test
        void shouldExecuteAlreadyClaimedAnalysisSuccessfully() throws Exception {

                UUID claimToken = UUID.randomUUID();
                ClaimedIssueAnalysis claimedAnalysis = new ClaimedIssueAnalysis(
                                analysisId,
                                claimToken,
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                input);

                when(chatModelPort.analyze(input, List.of())).thenReturn(result);

                executionService.execute(claimedAnalysis);

                IssueInvestigationReport expectedReport =
                                IssueInvestigationReport.create(
                                                result,
                                                KnowledgeRetrievalMode.LEXICAL,
                                                List.of());

                String expectedJson = objectMapper.writeValueAsString(expectedReport);

                verify(chatModelPort).analyze(input, List.of());

                verify(lifecycleService).complete(
                                analysisId,
                                claimToken,
                                expectedJson);

                verify(lifecycleService, never()).claimById(
                                any(),
                                anyString(),
                                anyString());

                verify(lifecycleService, never()).fail(
                                any(),
                                any(),
                                anyString(),
                                anyString());
        }

        @Test
        void shouldMarkAlreadyClaimedAnalysisFailedWhenProviderThrows() {

                UUID claimToken = UUID.randomUUID();
                ClaimedIssueAnalysis claimedAnalysis = new ClaimedIssueAnalysis(
                                analysisId,
                                claimToken,
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                input);

                when(chatModelPort.analyze(input, List.of()))
                                .thenThrow(new RuntimeException("Provider unavailable"));

                assertDoesNotThrow(
                                () -> executionService.execute(claimedAnalysis));

                verify(lifecycleService).fail(
                                analysisId,
                                claimToken,
                                "AI_ANALYSIS_FAILED",
                                "AI analysis could not be completed. Please try again.");

                verify(lifecycleService, never()).claimById(
                                any(),
                                anyString(),
                                anyString());

                verify(lifecycleService, never()).complete(
                                any(),
                                any(),
                                anyString());
        }

        @Test
        void shouldCancelHeartbeatAfterSuccessfulExecution() {

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(chatModelPort.analyze(input, List.of())).thenReturn(result);

                executionService.execute(claimed);

                verify(heartbeatService).start(claimed);
                verify(heartbeatFuture).cancel(false);
        }

        @Test
        void shouldCancelHeartbeatWhenExecutionFails() {

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(chatModelPort.analyze(input, List.of()))
                                .thenThrow(new RuntimeException("Provider unavailable"));

                executionService.execute(claimed);

                verify(heartbeatService).start(claimed);
                verify(heartbeatFuture).cancel(false);
        }

        @Test
        void shouldNotApplyHardComponentFilterDuringInvestigationRetrieval() throws Exception {

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                KnowledgeSearchResult relatedKnowledge = new KnowledgeSearchResult(
                                UUID.randomUUID(),
                                1,
                                "Renewal calculation mismatch in billing service.",
                                "Previous premium is added to the revised premium.",
                                "Billing",
                                "Shared premium formula drift.",
                                "Recalculate using current terms.",
                                null,
                                List.of(),
                                "Verified by tests.",
                                null,
                                null,
                                List.of("premium"),
                                Instant.parse("2026-12-27T10:00:00Z"));

                InvestigationEvidence relatedEvidence = new InvestigationEvidence(
                                relatedKnowledge.id(),
                                1,
                                KnowledgeApplicability.RELATED,
                                "The issue and historical knowledge refer to different components.",
                                relatedKnowledge.problem(),
                                relatedKnowledge.symptoms(),
                                relatedKnowledge.component(),
                                relatedKnowledge.rootCause(),
                                relatedKnowledge.resolutionSteps(),
                                relatedKnowledge.preconditions(),
                                relatedKnowledge.affectedVersions(),
                                relatedKnowledge.verification(),
                                relatedKnowledge.limitations(),
                                relatedKnowledge.rollback(),
                                relatedKnowledge.tags());

                when(knowledgeRetrievalService.searchForInvestigationWithPreferredComponent(
                                eq(claimed.organizationId()),
                                eq(claimed.projectId()),
                                eq(claimed.requestedBy()),
                                anyString(),
                                isNull(),
                                eq(input.component()),
                                isNull(),
                                eq(8)))
                                .thenReturn(new KnowledgeInvestigationSearchResult(
                                                List.of(relatedKnowledge),
                                                KnowledgeSearchMode.HYBRID));

                when(evidenceFactory.create(input, relatedKnowledge))
                                .thenReturn(relatedEvidence);

                when(chatModelPort.analyze(input, List.of(relatedEvidence)))
                                .thenReturn(result);

                executionService.execute(claimed);

                verify(knowledgeRetrievalService).searchForInvestigationWithPreferredComponent(
                                eq(claimed.organizationId()),
                                eq(claimed.projectId()),
                                eq(claimed.requestedBy()),
                                contains(input.component()),
                                isNull(),
                                eq(input.component()),
                                isNull(),
                                eq(8));

                verify(evidenceFactory).create(input, relatedKnowledge);
                verify(chatModelPort).analyze(input, List.of(relatedEvidence));
        }

        @Test
        void shouldMarkAnalysisFailedWhenHeartbeatSchedulingFails() {

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(heartbeatService.start(claimed))
                                .thenThrow(new RejectedExecutionException(
                                                "Heartbeat scheduler is shutting down"));

                assertDoesNotThrow(
                                () -> executionService.execute(claimed));

                verify(heartbeatService).start(claimed);

                verify(lifecycleService).fail(
                                analysisId,
                                claimed.claimToken(),
                                "AI_ANALYSIS_FAILED",
                                "AI analysis could not be completed. Please try again.");

                verifyNoInteractions(chatModelPort);

                verify(heartbeatFuture, never()).cancel(false);

                verify(lifecycleService, never()).complete(
                                any(),
                                any(),
                                anyString());
        }
}