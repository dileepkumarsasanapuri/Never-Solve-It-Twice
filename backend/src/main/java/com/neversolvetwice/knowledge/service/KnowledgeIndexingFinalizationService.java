package com.neversolvetwice.knowledge.service;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.neversolvetwice.issue.ai.config.EmbeddingProperties;
import com.neversolvetwice.knowledge.entity.KnowledgeIndexingTask;
import com.neversolvetwice.knowledge.entity.LearningIndexingStatus;
import com.neversolvetwice.knowledge.entity.LearningLifecycleStatus;
import com.neversolvetwice.knowledge.entity.LearningProposal;
import com.neversolvetwice.knowledge.entity.OutboxEvent;
import com.neversolvetwice.knowledge.model.EmbeddingResult;
import com.neversolvetwice.knowledge.repository.KnowledgeEmbeddingRepository;
import com.neversolvetwice.knowledge.repository.LearningProposalRepository;
import com.neversolvetwice.knowledge.repository.OutboxEventRepository;

@Service
public class KnowledgeIndexingFinalizationService {

    private final OutboxEventRepository outboxEventRepository;
    private final LearningProposalRepository learningProposalRepository;
    private final KnowledgeEmbeddingRepository knowledgeEmbeddingRepository;
    private final EmbeddingProperties embeddingProperties;

    public KnowledgeIndexingFinalizationService(
            OutboxEventRepository outboxEventRepository,
            LearningProposalRepository learningProposalRepository,
            KnowledgeEmbeddingRepository knowledgeEmbeddingRepository,
            EmbeddingProperties embeddingProperties) {

        this.outboxEventRepository = outboxEventRepository;
        this.learningProposalRepository = learningProposalRepository;
        this.knowledgeEmbeddingRepository = knowledgeEmbeddingRepository;
        this.embeddingProperties = embeddingProperties;
    }

    /**
     * Finalizes indexing in one database transaction.
     *
     * @return true when the proposal was indexed;
     *         false when the event was obsolete and safely acknowledged.
     */
    @Transactional
    public boolean finalizeIndexing(
            KnowledgeIndexingTask task,
            EmbeddingResult embedding) {

        if (task == null || embedding == null) {
            throw new IllegalArgumentException(
                    "Indexing task and embedding are required.");
        }

        OutboxEvent event = outboxEventRepository
                .findByIdForUpdate(task.eventId())
                .orElseThrow(() -> new IllegalStateException(
                        "Outbox event no longer exists."));

        if (!task.leaseOwner().equals(event.getLeaseOwner())) {
            throw new IllegalStateException(
                    "Worker no longer owns the outbox event.");
        }

        if (!"LEARNING".equals(event.getAggregateType())
                || !"INDEX_LEARNING".equals(event.getEventType())) {
            throw new IllegalStateException(
                    "Unsupported outbox event type.");
        }

        if (!task.learningId().equals(event.getAggregateId())
                || !task.organizationId().equals(event.getOrganizationId())
                || !task.projectId().equals(event.getProjectId())
                || task.revision() != event.getAggregateRevision()
                || !task.embeddingModelId().equals(event.getEmbeddingModelId())) {
            throw new IllegalStateException(
                    "Indexing task does not match the claimed outbox event.");
        }

        String configuredModelId = embeddingProperties.getProvider().trim()
                + ":"
                + embeddingProperties.getModel().trim();

        if (!configuredModelId.equals(event.getEmbeddingModelId())) {
            throw new IllegalStateException(
                    "Outbox event embedding model does not match "
                            + "the configured embedding provider.");
        }

        if (embedding.dimensions() != embeddingProperties.getDimensions()) {
            throw new IllegalArgumentException(
                    "Embedding dimensions do not match configuration.");
        }

        LearningProposal proposal = learningProposalRepository
                .findByIdAndOrganizationIdAndProjectIdForUpdate(
                        event.getAggregateId(),
                        event.getOrganizationId(),
                        event.getProjectId())
                .orElseThrow(() -> new IllegalStateException(
                        "Learning proposal referenced by the event was not found."));

        Instant now = Instant.now();

        boolean currentApprovedRevision = proposal.getLifecycleStatus() == LearningLifecycleStatus.APPROVED
                && proposal.getRevision() == task.revision()
                && proposal.getApprovedRevision() != null
                && proposal.getApprovedRevision() == task.revision();

        if (!currentApprovedRevision) {
            event.markProcessed(task.leaseOwner(), now);
            outboxEventRepository.saveAndFlush(event);
            return false;
        }

        if (proposal.getIndexingStatus() != LearningIndexingStatus.PROCESSING) {
            throw new IllegalStateException(
                    "Proposal must be processing before indexing can be finalized.");
        }

        boolean isReindex = Boolean.TRUE.equals(event.getPayload().get("reindex"));

        int rowsUpdated = isReindex
                ? knowledgeEmbeddingRepository.upsertForReindex(
                        proposal.getId(),
                        proposal.getOrganizationId(),
                        proposal.getProjectId(),
                        task.revision(),
                        task.embeddingModelId(),
                        embeddingProperties.getDimensions(),
                        task.contentHash(),
                        embedding)
                : knowledgeEmbeddingRepository.upsertIfNotOlder(
                        proposal.getId(),
                        proposal.getOrganizationId(),
                        proposal.getProjectId(),
                        task.revision(),
                        task.embeddingModelId(),
                        embeddingProperties.getDimensions(),
                        task.contentHash(),
                        embedding);

        if (rowsUpdated != 1) {
            throw new IllegalStateException(
                    "Embedding projection was not inserted or updated.");
        }

        proposal.markIndexed(task.revision());

        event.markProcessed(task.leaseOwner(), now);

        learningProposalRepository.saveAndFlush(proposal);
        outboxEventRepository.saveAndFlush(event);

        return true;
    }
}