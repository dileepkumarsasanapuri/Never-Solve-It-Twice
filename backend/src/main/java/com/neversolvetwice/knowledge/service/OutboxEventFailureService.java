package com.neversolvetwice.knowledge.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.neversolvetwice.knowledge.entity.ClaimedOutboxEvent;
import com.neversolvetwice.knowledge.entity.LearningIndexingStatus;
import com.neversolvetwice.knowledge.entity.LearningLifecycleStatus;
import com.neversolvetwice.knowledge.entity.LearningProposal;
import com.neversolvetwice.knowledge.entity.OutboxEvent;
import com.neversolvetwice.knowledge.repository.LearningProposalRepository;
import com.neversolvetwice.knowledge.repository.OutboxEventRepository;

@Service
public class OutboxEventFailureService {

    private static final int MAX_ATTEMPTS = 5;

    private final OutboxEventRepository outboxEventRepository;
    private final LearningProposalRepository learningProposalRepository;
    private final MeterRegistry meterRegistry;

    public OutboxEventFailureService(
            OutboxEventRepository outboxEventRepository,
            LearningProposalRepository learningProposalRepository,
            MeterRegistry meterRegistry) {

        this.outboxEventRepository = outboxEventRepository;
        this.learningProposalRepository = learningProposalRepository;
        this.meterRegistry = meterRegistry;
    }

    @Transactional
    public void handleFailure(
            ClaimedOutboxEvent claimedEvent,
            String errorCategory) {

        if (claimedEvent == null) {
            throw new IllegalArgumentException(
                    "Claimed outbox event is required.");
        }

        if (errorCategory == null
                || errorCategory.isBlank()
                || errorCategory.trim().length() > 100) {
            throw new IllegalArgumentException(
                    "A valid error category is required.");
        }

        OutboxEvent event = outboxEventRepository
                .findByIdForUpdate(claimedEvent.eventId())
                .orElseThrow(() -> new IllegalStateException(
                        "Outbox event no longer exists."));

        if (!claimedEvent.leaseOwner().equals(event.getLeaseOwner())) {
            throw new IllegalStateException(
                    "Worker no longer owns the outbox event.");
        }

        Instant now = Instant.now();

        Optional<LearningProposal> proposalOptional = learningProposalRepository
                .findByIdAndOrganizationIdAndProjectIdForUpdate(
                        event.getAggregateId(),
                        event.getOrganizationId(),
                        event.getProjectId());

        if (proposalOptional.isPresent()) {
            LearningProposal proposal = proposalOptional.get();

            boolean currentApprovedRevision = proposal.getLifecycleStatus() == LearningLifecycleStatus.APPROVED
                    && proposal.getRevision() == event.getAggregateRevision()
                    && proposal.getApprovedRevision() != null
                    && proposal.getApprovedRevision() == event.getAggregateRevision();

            if (!currentApprovedRevision) {
                acknowledge(event, claimedEvent, now);
                return;
            }

            LearningIndexingStatus status = proposal.getIndexingStatus();

            if (status == LearningIndexingStatus.INDEXED) {
                acknowledge(event, claimedEvent, now);
                return;
            }

            if (!isRetryableIndexingStatus(status)) {
                deadLetter(event, claimedEvent, now, errorCategory);
                return;
            }

            if (event.getAttempts() >= MAX_ATTEMPTS) {
                proposal.markIndexingFailed(event.getAggregateRevision());
                learningProposalRepository.saveAndFlush(proposal);

                deadLetter(event, claimedEvent, now, errorCategory);
                return;
            }

            proposal.markIndexingRetry(event.getAggregateRevision());
            learningProposalRepository.saveAndFlush(proposal);
        } else if (event.getAttempts() >= MAX_ATTEMPTS) {
            deadLetter(event, claimedEvent, now, errorCategory);
            return;
        }

        event.scheduleRetry(
                claimedEvent.leaseOwner(),
                now,
                now.plus(retryDelay(event.getAttempts())),
                errorCategory.trim());

        outboxEventRepository.saveAndFlush(event);
        meterRegistry.counter("nst.knowledge.indexing.retries").increment();
    }

    private boolean isRetryableIndexingStatus(
            LearningIndexingStatus status) {

        return status == LearningIndexingStatus.PENDING
                || status == LearningIndexingStatus.PROCESSING
                || status == LearningIndexingStatus.RETRYING;
    }

    private Duration retryDelay(int attempts) {

        if (attempts < 1 || attempts >= MAX_ATTEMPTS) {
            throw new IllegalArgumentException(
                    "Retry delay is only available for attempts 1 to 4.");
        }

        return Duration.ofSeconds(5L * (1L << (attempts - 1)));
    }

    private void acknowledge(
            OutboxEvent event,
            ClaimedOutboxEvent claimedEvent,
            Instant now) {

        event.markProcessed(claimedEvent.leaseOwner(), now);
        outboxEventRepository.saveAndFlush(event);
    }

    private void deadLetter(
            OutboxEvent event,
            ClaimedOutboxEvent claimedEvent,
            Instant now,
            String errorCategory) {

        event.markDeadLettered(
                claimedEvent.leaseOwner(),
                now,
                errorCategory.trim());

        outboxEventRepository.saveAndFlush(event);
        meterRegistry.counter("nst.knowledge.indexing.dead_lettered").increment();
    }
}