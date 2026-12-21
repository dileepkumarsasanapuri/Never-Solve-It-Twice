package com.neversolvetwice.issue.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.IssueAnalysisResult;
import com.neversolvetwice.issue.ai.port.ChatModelPort;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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

                executionService = new IssueAnalysisExecutionService(
                                lifecycleService,
                                heartbeatService,
                                chatModelPort,
                                objectMapper);
        }

        private void stubProviderMetadata() {
                when(chatModelPort.providerName()).thenReturn("test-provider");
                when(chatModelPort.modelName()).thenReturn("test-model");
        }

        private ClaimedIssueAnalysis createClaimedAnalysis() {
                return new ClaimedIssueAnalysis(
                                analysisId,
                                UUID.randomUUID(),
                                input);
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

                when(chatModelPort.analyze(input)).thenReturn(result);

                executionService.execute(analysisId);

                String expectedJson = objectMapper.writeValueAsString(result);

                verify(lifecycleService).claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                verify(chatModelPort).analyze(input);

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

                when(chatModelPort.analyze(input))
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
        void shouldMarkAnalysisFailedWhenProviderReturnsNull() {

                stubProviderMetadata();

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model"))
                                .thenReturn(claimed);

                when(chatModelPort.analyze(input)).thenReturn(null);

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

                when(chatModelPort.analyze(input)).thenReturn(result);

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
                                input);

                when(chatModelPort.analyze(input)).thenReturn(result);

                executionService.execute(claimedAnalysis);

                String expectedJson = objectMapper.writeValueAsString(result);

                verify(chatModelPort).analyze(input);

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
                                input);

                when(chatModelPort.analyze(input))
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

                when(chatModelPort.analyze(input)).thenReturn(result);

                executionService.execute(claimed);

                verify(heartbeatService).start(claimed);
                verify(heartbeatFuture).cancel(false);
        }

        @Test
        void shouldCancelHeartbeatWhenExecutionFails() {

                ClaimedIssueAnalysis claimed = createClaimedAnalysis();

                when(chatModelPort.analyze(input))
                                .thenThrow(new RuntimeException("Provider unavailable"));

                executionService.execute(claimed);

                verify(heartbeatService).start(claimed);
                verify(heartbeatFuture).cancel(false);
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