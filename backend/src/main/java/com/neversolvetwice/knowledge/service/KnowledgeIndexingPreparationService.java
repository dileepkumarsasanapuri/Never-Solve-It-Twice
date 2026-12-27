
package com.neversolvetwice.knowledge.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.neversolvetwice.issue.ai.config.EmbeddingProperties;
import com.neversolvetwice.knowledge.entity.ClaimedOutboxEvent;
import com.neversolvetwice.knowledge.entity.KnowledgeIndexingTask;
import com.neversolvetwice.knowledge.entity.LearningIndexingStatus;
import com.neversolvetwice.knowledge.entity.LearningLifecycleStatus;
import com.neversolvetwice.knowledge.entity.LearningProposal;
import com.neversolvetwice.knowledge.entity.OutboxEvent;
import com.neversolvetwice.knowledge.repository.LearningProposalRepository;
import com.neversolvetwice.knowledge.repository.OutboxEventRepository;

@Service
public class KnowledgeIndexingPreparationService {

        private final OutboxEventRepository outboxEventRepository;
        private final LearningProposalRepository learningProposalRepository;
        private final LearningEmbeddingDocumentBuilder documentBuilder;
        private final LearningEmbeddingContentHasher contentHasher;
        private final EmbeddingProperties embeddingProperties;

        public KnowledgeIndexingPreparationService(
                        OutboxEventRepository outboxEventRepository,
                        LearningProposalRepository learningProposalRepository,
                        LearningEmbeddingDocumentBuilder documentBuilder,
                        LearningEmbeddingContentHasher contentHasher,
                        EmbeddingProperties embeddingProperties) {

                this.outboxEventRepository = outboxEventRepository;
                this.learningProposalRepository = learningProposalRepository;
                this.documentBuilder = documentBuilder;
                this.contentHasher = contentHasher;
                this.embeddingProperties = embeddingProperties;
        }

        /**
         * Prepares an approved proposal for embedding.
         *
         * The transaction ends before the caller invokes the embedding provider.
         *
         * @return a task when indexing should proceed;
         *         empty when the event is obsolete and has been acknowledged.
         */
        @Transactional
        public Optional<KnowledgeIndexingTask> prepare(
                        ClaimedOutboxEvent claimedEvent) {

                if (claimedEvent == null) {
                        throw new IllegalArgumentException(
                                        "Claimed outbox event is required.");
                }

                OutboxEvent event = outboxEventRepository
                                .findByIdForUpdate(claimedEvent.eventId())
                                .orElseThrow(() -> new IllegalStateException(
                                                "Outbox event no longer exists."));

                Instant now = Instant.now();

                if (!claimedEvent.leaseOwner().equals(event.getLeaseOwner())) {
                        throw new IllegalStateException(
                                        "Worker no longer owns the outbox event.");
                }

                if (!"LEARNING".equals(event.getAggregateType())
                                || !"INDEX_LEARNING".equals(event.getEventType())) {
                        throw new IllegalStateException(
                                        "Unsupported outbox event type.");
                }

                String configuredModelId = embeddingProperties.getProvider().trim()
                                + ":"
                                + embeddingProperties.getModel().trim();

                if (!configuredModelId.equals(event.getEmbeddingModelId())) {
                        throw new IllegalStateException(
                                        "Outbox event embedding model does not match "
                                                        + "the configured embedding provider.");
                }

                LearningProposal proposal = learningProposalRepository
                                .findByIdAndOrganizationIdAndProjectIdForUpdate(
                                                event.getAggregateId(),
                                                event.getOrganizationId(),
                                                event.getProjectId())
                                .orElseThrow(() -> new IllegalStateException(
                                                "Learning proposal referenced by the event was not found."));

                boolean currentApprovedRevision = proposal.getLifecycleStatus() == LearningLifecycleStatus.APPROVED
                                && proposal.getRevision() == event.getAggregateRevision()
                                && proposal.getApprovedRevision() != null
                                && proposal.getApprovedRevision() == event.getAggregateRevision();

                if (!currentApprovedRevision) {
                        event.markProcessed(claimedEvent.leaseOwner(), now);
                        outboxEventRepository.saveAndFlush(event);
                        return Optional.empty();
                }

                LearningIndexingStatus status = proposal.getIndexingStatus();

                if (status != LearningIndexingStatus.PENDING
                                && status != LearningIndexingStatus.RETRYING
                                && status != LearningIndexingStatus.PROCESSING) {
                        throw new IllegalStateException(
                                        "Proposal is not in a state that permits indexing.");
                }

                if (status != LearningIndexingStatus.PROCESSING) {
                        proposal.startIndexing(event.getAggregateRevision());
                        learningProposalRepository.saveAndFlush(proposal);
                }

                String document = documentBuilder.build(proposal);
                String contentHash = contentHasher.sha256(document);

                return Optional.of(new KnowledgeIndexingTask(
                                event.getId(),
                                claimedEvent.leaseOwner(),
                                proposal.getId(),
                                proposal.getOrganizationId(),
                                proposal.getProjectId(),
                                proposal.getRevision(),
                                event.getEmbeddingModelId(),
                                document,
                                contentHash));
        }

        // private String sha256(String document) {
        // try {
        // byte[] digest = MessageDigest.getInstance("SHA-256")
        // .digest(document.getBytes(StandardCharsets.UTF_8));

        // return HexFormat.of().formatHex(digest);

        // } catch (NoSuchAlgorithmException exception) {
        // throw new IllegalStateException(
        // "SHA-256 algorithm is unavailable.",
        // exception);
        // }
        // }
}