
package com.neversolvetwice.knowledge.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.neversolvetwice.knowledge.entity.ClaimedOutboxEvent;
import com.neversolvetwice.knowledge.entity.LearningIndexingStatus;
import com.neversolvetwice.knowledge.entity.LearningLifecycleStatus;
import com.neversolvetwice.knowledge.entity.LearningProposal;
import com.neversolvetwice.knowledge.entity.OutboxEvent;
import com.neversolvetwice.knowledge.repository.LearningProposalRepository;
import com.neversolvetwice.knowledge.repository.OutboxEventRepository;

@ExtendWith(MockitoExtension.class)
class OutboxEventFailureServiceTest {

        private static final String LEASE_OWNER = "worker-1";
        private static final String ERROR_CATEGORY = "EMBEDDING_PROVIDER_ERROR";

        @Mock
        private OutboxEventRepository outboxEventRepository;

        @Mock
        private LearningProposalRepository learningProposalRepository;

        @Mock
        private OutboxEvent event;

        @Mock
        private LearningProposal proposal;

        private SimpleMeterRegistry meterRegistry;
        private OutboxEventFailureService service;

        private UUID eventId;
        private UUID learningId;
        private UUID organizationId;
        private UUID projectId;
        private ClaimedOutboxEvent claimedEvent;

        @BeforeEach
        void setUp() {
                meterRegistry = new SimpleMeterRegistry();
                service = new OutboxEventFailureService(
                                outboxEventRepository,
                                learningProposalRepository,
                                meterRegistry);

                eventId = UUID.randomUUID();
                learningId = UUID.randomUUID();
                organizationId = UUID.randomUUID();
                projectId = UUID.randomUUID();

                claimedEvent = new ClaimedOutboxEvent(eventId, LEASE_OWNER);

                when(outboxEventRepository.findByIdForUpdate(eventId))
                                .thenReturn(Optional.of(event));

                when(event.getLeaseOwner()).thenReturn(LEASE_OWNER);
                when(event.getAggregateId()).thenReturn(learningId);
                when(event.getOrganizationId()).thenReturn(organizationId);
                when(event.getProjectId()).thenReturn(projectId);

                when(learningProposalRepository
                                .findByIdAndOrganizationIdAndProjectIdForUpdate(
                                                learningId, organizationId, projectId))
                                .thenReturn(Optional.of(proposal));
        }

        private void stubActiveProcessingProposal() {
                when(event.getAggregateRevision()).thenReturn(1);
                when(proposal.getLifecycleStatus())
                                .thenReturn(LearningLifecycleStatus.APPROVED);
                when(proposal.getRevision()).thenReturn(1);
                when(proposal.getApprovedRevision()).thenReturn(1);
                when(proposal.getIndexingStatus())
                                .thenReturn(LearningIndexingStatus.PROCESSING);
        }

        @Test
        void shouldScheduleRetryWithFiveSecondDelayOnFirstAttempt() {
                stubActiveProcessingProposal();
                when(event.getAttempts()).thenReturn(1);

                service.handleFailure(claimedEvent, ERROR_CATEGORY);

                ArgumentCaptor<Instant> failureTime = ArgumentCaptor.forClass(Instant.class);
                ArgumentCaptor<Instant> retryTime = ArgumentCaptor.forClass(Instant.class);

                verify(event).scheduleRetry(
                                eq(LEASE_OWNER),
                                failureTime.capture(),
                                retryTime.capture(),
                                eq(ERROR_CATEGORY));

                assertEquals(
                                Duration.ofSeconds(5),
                                Duration.between(
                                                failureTime.getValue(),
                                                retryTime.getValue()));

                verify(proposal).markIndexingRetry(1);
                verify(learningProposalRepository).saveAndFlush(proposal);
                verify(outboxEventRepository).saveAndFlush(event);
                assertEquals(1.0, meterRegistry.counter("nst.knowledge.indexing.retries").count());
        }

        @Test
        void shouldDeadLetterEventOnFifthAttempt() {
                stubActiveProcessingProposal();
                when(event.getAttempts()).thenReturn(5);

                service.handleFailure(claimedEvent, ERROR_CATEGORY);

                verify(proposal).markIndexingFailed(1);
                verify(learningProposalRepository).saveAndFlush(proposal);

                verify(event).markDeadLettered(
                                eq(LEASE_OWNER),
                                any(Instant.class),
                                eq(ERROR_CATEGORY));

                verify(event, never()).scheduleRetry(
                                any(),
                                any(),
                                any(),
                                any());
                assertEquals(1.0, meterRegistry.counter("nst.knowledge.indexing.dead_lettered").count());
        }

        @Test
        void shouldAcknowledgeEventWhenProposalIsAlreadyIndexed() {
                stubActiveProcessingProposal();

                when(proposal.getIndexingStatus())
                                .thenReturn(LearningIndexingStatus.INDEXED);

                service.handleFailure(claimedEvent, ERROR_CATEGORY);

                verify(event).markProcessed(
                                eq(LEASE_OWNER),
                                any(Instant.class));

                verify(outboxEventRepository).saveAndFlush(event);

                verify(event, never()).scheduleRetry(
                                any(),
                                any(),
                                any(),
                                any());

                verify(event, never()).markDeadLettered(
                                any(),
                                any(),
                                any());

                verify(proposal, never()).markIndexingRetry(1);
                verify(proposal, never()).markIndexingFailed(1);
                verify(learningProposalRepository, never()).saveAndFlush(proposal);
        }

        @Test
        void shouldAcknowledgeEventWhenProposalIsNoLongerCurrent() {
                when(proposal.getLifecycleStatus())
                                .thenReturn(LearningLifecycleStatus.SUPERSEDED);

                service.handleFailure(claimedEvent, ERROR_CATEGORY);

                verify(event).markProcessed(
                                eq(LEASE_OWNER),
                                any(Instant.class));

                verify(event, never()).scheduleRetry(
                                any(),
                                any(),
                                any(),
                                any());

                verify(proposal, never()).markIndexingRetry(1);
                verify(proposal, never()).markIndexingFailed(1);
        }
}
