
package com.neversolvetwice.knowledge.service;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.neversolvetwice.issue.ai.config.EmbeddingProperties;
import com.neversolvetwice.issue.entity.Issue;
import com.neversolvetwice.issue.entity.Resolution;
import com.neversolvetwice.issue.entity.VerificationRecord;
import com.neversolvetwice.issue.repository.IssueRepository;
import com.neversolvetwice.issue.repository.ResolutionRepository;
import com.neversolvetwice.issue.repository.VerificationRecordRepository;
import com.neversolvetwice.knowledge.dto.KnowledgeInvestigationSearchResult;
import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;
import com.neversolvetwice.knowledge.dto.LearningDetailResponse;
import com.neversolvetwice.knowledge.dto.LearningProvenanceResponse;
import com.neversolvetwice.knowledge.dto.ReviewProvenanceResponse;
import com.neversolvetwice.knowledge.dto.SourceIssueResponse;
import com.neversolvetwice.knowledge.dto.SourceResolutionResponse;
import com.neversolvetwice.knowledge.dto.VerificationProvenanceResponse;
import com.neversolvetwice.knowledge.entity.LearningProposal;
import com.neversolvetwice.knowledge.entity.LearningReview;
import com.neversolvetwice.knowledge.model.EmbeddingResult;
import com.neversolvetwice.knowledge.model.KnowledgeSearchMode;
import com.neversolvetwice.knowledge.port.EmbeddingPort;
import com.neversolvetwice.knowledge.repository.KnowledgeRetrievalRepository;
import com.neversolvetwice.knowledge.repository.LearningProposalRepository;
import com.neversolvetwice.knowledge.repository.LearningReviewRepository;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;
import com.neversolvetwice.project.repository.ProjectMembershipRepository;
import com.neversolvetwice.project.repository.ProjectRepository;

@Service
public class KnowledgeRetrievalService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_INVESTIGATION_RESULTS = 8;

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository organizationMembershipRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository projectMembershipRepository;
    private final KnowledgeRetrievalRepository knowledgeRetrievalRepository;
    private final LearningProposalRepository learningProposalRepository;
    private final LearningReviewRepository learningReviewRepository;
    private final ResolutionRepository resolutionRepository;
    private final IssueRepository issueRepository;
    private final VerificationRecordRepository verificationRecordRepository;
    private final EmbeddingProperties embeddingProperties;
    private final ObjectProvider<EmbeddingPort> embeddingPortProvider;

    public KnowledgeRetrievalService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository organizationMembershipRepository,
            ProjectRepository projectRepository,
            ProjectMembershipRepository projectMembershipRepository,
            KnowledgeRetrievalRepository knowledgeRetrievalRepository,
            LearningProposalRepository learningProposalRepository,
            LearningReviewRepository learningReviewRepository,
            ResolutionRepository resolutionRepository,
            IssueRepository issueRepository,
            VerificationRecordRepository verificationRecordRepository,
            EmbeddingProperties embeddingProperties,
            ObjectProvider<EmbeddingPort> embeddingPortProvider) {

        this.organizationRepository = organizationRepository;
        this.organizationMembershipRepository = organizationMembershipRepository;
        this.projectRepository = projectRepository;
        this.projectMembershipRepository = projectMembershipRepository;
        this.knowledgeRetrievalRepository = knowledgeRetrievalRepository;
        this.learningProposalRepository = learningProposalRepository;
        this.learningReviewRepository = learningReviewRepository;
        this.resolutionRepository = resolutionRepository;
        this.issueRepository = issueRepository;
        this.verificationRecordRepository = verificationRecordRepository;
        this.embeddingProperties = embeddingProperties;
        this.embeddingPortProvider = embeddingPortProvider;
    }

    @Transactional(readOnly = true)
    public Page<KnowledgeSearchResult> browse(
            UUID organizationId,
            UUID projectId,
            UUID authenticatedUserId,
            String component,
            String tag,
            int page,
            int size) {

        authorizeProjectAccess(organizationId, projectId, authenticatedUserId);

        Pageable pageable = createPageable(page, size);

        return knowledgeRetrievalRepository.browse(
                organizationId,
                projectId,
                normalizeOptional(component),
                normalizeOptional(tag),
                pageable);
    }

    @Transactional(readOnly = true)
    public Page<KnowledgeSearchResult> search(
            UUID organizationId,
            UUID projectId,
            UUID authenticatedUserId,
            String query,
            String component,
            String tag,
            int page,
            int size) {

        authorizeProjectAccess(organizationId, projectId, authenticatedUserId);

        if (query == null || query.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Search query must not be blank.");
        }

        Pageable pageable = createPageable(page, size);

        if (!embeddingProperties.isEnabled()
                || !embeddingProperties.isConfigurationComplete()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Knowledge semantic search is not configured.");
        }

        EmbeddingPort embeddingPort = embeddingPortProvider.getIfAvailable();

        if (embeddingPort == null) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Knowledge embedding provider is unavailable.");
        }

        EmbeddingResult embedding = embeddingPort.embed(
                "task: search result | query: " + query.trim());

        if (embedding.dimensions() != embeddingProperties.getDimensions()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Query embedding dimensions do not match the configured model.");
        }

        float[] queryVector = toFloatArray(embedding);

        String embeddingModelId = embeddingPort.providerName().trim()
                + ":"
                + embeddingPort.modelName().trim();

        return knowledgeRetrievalRepository.search(
                organizationId,
                projectId,
                normalizeOptional(component),
                normalizeOptional(tag),
                embeddingModelId,
                embeddingProperties.getDimensions(),
                query.trim(),
                queryVector,
                pageable);
    }

    @Transactional(readOnly = true)
    public List<KnowledgeSearchResult> searchForInvestigation(
            UUID organizationId,
            UUID projectId,
            UUID requestedBy,
            String query,
            String component,
            String tag,
            int limit) {

        return searchForInvestigationWithMode(
                organizationId,
                projectId,
                requestedBy,
                query,
                component,
                tag,
                limit)
                .results();
    }

    @Transactional(readOnly = true)
    public KnowledgeInvestigationSearchResult searchForInvestigationWithMode(
            UUID organizationId,
            UUID projectId,
            UUID requestedBy,
            String query,
            String component,
            String tag,
            int limit) {

        authorizeProjectAccess(organizationId, projectId, requestedBy);

        if (query == null || query.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Investigation search query must not be blank.");
        }

        if (limit < 1 || limit > MAX_INVESTIGATION_RESULTS) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Investigation search limit must be between 1 and 8.");
        }

        String normalizedQuery = query.trim();
        String normalizedComponent = normalizeOptional(component);
        String normalizedTag = normalizeOptional(tag);

        Pageable pageable = PageRequest.of(0, limit);

        boolean embeddingsConfigured = embeddingProperties.isEnabled()
                && embeddingProperties.isConfigurationComplete();

        EmbeddingPort embeddingPort = embeddingsConfigured
                ? embeddingPortProvider.getIfAvailable()
                : null;

        if (embeddingPort == null) {
            List<KnowledgeSearchResult> results =
                    knowledgeRetrievalRepository.lexicalSearch(
                            organizationId,
                            projectId,
                            normalizedComponent,
                            normalizedTag,
                            normalizedQuery,
                            pageable)
                            .getContent();

            return new KnowledgeInvestigationSearchResult(
                    results,
                    KnowledgeSearchMode.LEXICAL);
        }

        EmbeddingResult embedding = embeddingPort.embed(
                "task: search result | query: " + normalizedQuery);

        if (embedding.dimensions() != embeddingProperties.getDimensions()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Query embedding dimensions do not match the configured model.");
        }

        float[] queryVector = toFloatArray(embedding);

        String embeddingModelId = embeddingPort.providerName().trim()
                + ":"
                + embeddingPort.modelName().trim();

        List<KnowledgeSearchResult> results =
                knowledgeRetrievalRepository.search(
                        organizationId,
                        projectId,
                        normalizedComponent,
                        normalizedTag,
                        embeddingModelId,
                        embeddingProperties.getDimensions(),
                        normalizedQuery,
                        queryVector,
                        pageable)
                        .getContent();

        return new KnowledgeInvestigationSearchResult(
                results,
                KnowledgeSearchMode.HYBRID);
    }

    @Transactional(readOnly = true)
    public LearningDetailResponse findById(
            UUID organizationId,
            UUID projectId,
            UUID authenticatedUserId,
            UUID learningId) {

        authorizeProjectAccess(organizationId, projectId, authenticatedUserId);

        KnowledgeSearchResult learning = knowledgeRetrievalRepository.findById(
                organizationId,
                projectId,
                learningId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning not found."));

        LearningProposal proposal = learningProposalRepository
                .findByIdAndOrganizationIdAndProjectId(
                        learningId,
                        organizationId,
                        projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning not found."));

        Resolution resolution = resolutionRepository
                .findByIdAndProjectIdAndOrganizationId(
                        proposal.getSourceResolutionId(),
                        projectId,
                        organizationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Source resolution not found."));

        Issue issue = issueRepository
                .findByIdAndProjectIdAndOrganizationId(
                        resolution.getIssueId(),
                        projectId,
                        organizationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Source issue not found."));

        List<VerificationProvenanceResponse> verifications = verificationRecordRepository
                .findAllByResolutionIdAndProjectIdAndOrganizationIdOrderByVerifiedAtDesc(
                        resolution.getId(),
                        projectId,
                        organizationId)
                .stream()
                .map(this::toVerificationProvenance)
                .toList();

        List<ReviewProvenanceResponse> reviews = learningReviewRepository
                .findAllByLearningIdAndProjectIdAndOrganizationIdOrderByCreatedAtDesc(
                        learningId,
                        projectId,
                        organizationId)
                .stream()
                .map(this::toReviewProvenance)
                .toList();

        LearningProvenanceResponse provenance = new LearningProvenanceResponse(
                proposal.getProposerId(),
                proposal.getApprovedBy(),
                proposal.getApprovedAt(),
                new SourceIssueResponse(
                        issue.getId(),
                        issue.getTitle(),
                        issue.getComponent(),
                        issue.getAffectedVersion()),
                new SourceResolutionResponse(
                        resolution.getId(),
                        resolution.getAuthorId(),
                        resolution.getChangeSummary(),
                        resolution.getStatus()),
                verifications,
                reviews);

        return new LearningDetailResponse(
                learning.id(),
                learning.problem(),
                learning.symptoms(),
                learning.component(),
                learning.rootCause(),
                learning.resolutionSteps(),
                learning.preconditions(),
                learning.affectedVersions(),
                learning.verification(),
                learning.limitations(),
                learning.rollback(),
                learning.tags(),
                proposal.getLifecycleStatus(),
                proposal.getIndexingStatus(),
                proposal.getRevision(),
                learning.indexedAt(),
                provenance);
    }

    private VerificationProvenanceResponse toVerificationProvenance(
            VerificationRecord record) {

        return new VerificationProvenanceResponse(
                record.getVerifierId(),
                record.getMethod(),
                record.getOutcome(),
                record.getVerifiedAt());
    }

    private ReviewProvenanceResponse toReviewProvenance(
            LearningReview review) {

        return new ReviewProvenanceResponse(
                review.getReviewerId(),
                review.getAction(),
                review.getComments(),
                review.getProposalRevision(),
                review.getCreatedAt());
    }

    private void authorizeProjectAccess(
            UUID organizationId,
            UUID projectId,
            UUID authenticatedUserId) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        projectRepository.findById(projectId)
                .filter(project -> project.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));

        boolean isOrganizationMember = organizationMembershipRepository
                .existsByOrganizationIdAndUserId(
                        organizationId,
                        authenticatedUserId);

        if (!isOrganizationMember) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        boolean isProjectMember = projectMembershipRepository
                .existsByProjectIdAndUserId(
                        projectId,
                        authenticatedUserId);

        if (!isProjectMember) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this project.");
        }
    }

    private Pageable createPageable(int page, int size) {

        if (page < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must not be negative.");
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page size must be between 1 and 50.");
        }

        return PageRequest.of(page, size);
    }

    private float[] toFloatArray(EmbeddingResult embedding) {

        float[] result = new float[embedding.dimensions()];

        for (int i = 0; i < result.length; i++) {
            double value = embedding.values().get(i);

            if (!Double.isFinite(value)
                    || value > Float.MAX_VALUE
                    || value < -Float.MAX_VALUE) {
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Query embedding contains values outside the supported range.");
            }

            result[i] = (float) value;
        }

        return result;
    }

    private String normalizeOptional(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}
