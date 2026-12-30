package com.neversolvetwice.knowledge.service;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.Arrays;
import java.util.List;

import com.neversolvetwice.common.util.PaginationUtils;
import com.neversolvetwice.knowledge.dto.UpdateLearningProposalRequest;
import com.neversolvetwice.knowledge.entity.LearningLifecycleStatus;
import com.neversolvetwice.issue.entity.Resolution;
import com.neversolvetwice.issue.entity.ResolutionStatus;
import com.neversolvetwice.issue.entity.VerificationOutcome;
import com.neversolvetwice.issue.repository.ResolutionRepository;
import com.neversolvetwice.issue.repository.VerificationRecordRepository;
import com.neversolvetwice.knowledge.dto.CreateLearningProposalRequest;
import com.neversolvetwice.knowledge.dto.LearningProposalResponse;
import com.neversolvetwice.knowledge.entity.LearningProposal;
import com.neversolvetwice.knowledge.repository.LearningProposalRepository;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;
import com.neversolvetwice.project.entity.Project;
import com.neversolvetwice.project.entity.ProjectMembership;
import com.neversolvetwice.project.entity.ProjectRole;
import com.neversolvetwice.project.entity.ProjectStatus;
import com.neversolvetwice.project.repository.ProjectMembershipRepository;
import com.neversolvetwice.project.repository.ProjectRepository;
import com.neversolvetwice.knowledge.dto.LearningReviewRequest;
import com.neversolvetwice.knowledge.dto.LearningReviewResponse;
import com.neversolvetwice.knowledge.dto.SupersedeLearningProposalRequest;
import com.neversolvetwice.knowledge.entity.LearningIndexingStatus;
import com.neversolvetwice.knowledge.repository.KnowledgeEmbeddingRepository;
import com.neversolvetwice.knowledge.entity.LearningReview;
import com.neversolvetwice.knowledge.entity.LearningReviewAction;
import com.neversolvetwice.knowledge.repository.LearningReviewRepository;
import com.neversolvetwice.knowledge.dto.LearningReviewResponse;
import com.neversolvetwice.issue.ai.config.EmbeddingProperties;
import com.neversolvetwice.knowledge.entity.OutboxEvent;
import com.neversolvetwice.knowledge.repository.OutboxEventRepository;

@Service
public class LearningProposalService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository organizationMembershipRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository projectMembershipRepository;
    private final ResolutionRepository resolutionRepository;
    private final VerificationRecordRepository verificationRecordRepository;
    private final LearningProposalRepository learningProposalRepository;
    private final LearningReviewRepository learningReviewRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final KnowledgeEmbeddingRepository knowledgeEmbeddingRepository;
    private final EmbeddingProperties embeddingProperties;

    public LearningProposalService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository organizationMembershipRepository,
            ProjectRepository projectRepository,
            ProjectMembershipRepository projectMembershipRepository,
            ResolutionRepository resolutionRepository,
            VerificationRecordRepository verificationRecordRepository,
            LearningProposalRepository learningProposalRepository,
            LearningReviewRepository learningReviewRepository,
            OutboxEventRepository outboxEventRepository,
            KnowledgeEmbeddingRepository knowledgeEmbeddingRepository,
            EmbeddingProperties embeddingProperties) {

        this.organizationRepository = organizationRepository;
        this.organizationMembershipRepository = organizationMembershipRepository;
        this.projectRepository = projectRepository;
        this.projectMembershipRepository = projectMembershipRepository;
        this.resolutionRepository = resolutionRepository;
        this.verificationRecordRepository = verificationRecordRepository;
        this.learningProposalRepository = learningProposalRepository;
        this.learningReviewRepository = learningReviewRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.knowledgeEmbeddingRepository = knowledgeEmbeddingRepository;
        this.embeddingProperties = embeddingProperties;
    }

    @Transactional
    public LearningProposalResponse createProposal(
            UUID organizationId,
            UUID projectId,
            CreateLearningProposalRequest request,
            UUID authenticatedUserId) {

        Project project = authorizeProposalCreation(
                organizationId,
                projectId,
                authenticatedUserId);

        requireActiveProject(project);

        Resolution resolution = findVerifiedResolution(
                organizationId,
                projectId,
                request.sourceResolutionId());

        LearningProposal proposal = new LearningProposal(
                organizationId,
                projectId,
                resolution.getId(),
                authenticatedUserId,
                request.problem().trim(),
                request.symptoms().trim(),
                request.component().trim(),
                request.rootCause().trim(),
                request.resolutionSteps().trim(),
                normalizeOptional(request.preconditions()),
                toArray(request.affectedVersions()),
                request.verification().trim(),
                normalizeOptional(request.limitations()),
                normalizeOptional(request.rollback()),
                toArray(request.tags()));

        proposal = learningProposalRepository.saveAndFlush(proposal);

        return LearningProposalResponse.from(proposal);
    }

    private Project authorizeProposalCreation(
            UUID organizationId,
            UUID projectId,
            UUID authenticatedUserId) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project = projectRepository.findById(projectId)
                .filter(p -> p.getOrganizationId().equals(organizationId))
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

        ProjectMembership membership = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (membership.getRole() == ProjectRole.PROJECT_VIEWER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Project viewers cannot create learning proposals.");
        }

        return project;
    }

    private void requireActiveProject(Project project) {
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Learning proposals cannot be created in an archived project.");
        }
    }

    private Resolution findVerifiedResolution(
            UUID organizationId,
            UUID projectId,
            UUID resolutionId) {

        Resolution resolution = resolutionRepository.findById(resolutionId)
                .filter(candidate -> candidate.getOrganizationId().equals(organizationId)
                        && candidate.getProjectId().equals(projectId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Resolution not found in this project."));

        if (resolution.getStatus() != ResolutionStatus.VERIFIED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A learning proposal can only be created from a verified resolution.");
        }

        boolean hasSuccessfulVerification = verificationRecordRepository
                .existsByResolutionIdAndProjectIdAndOrganizationIdAndOutcome(
                        resolutionId,
                        projectId,
                        organizationId,
                        VerificationOutcome.SUCCESS);

        if (!hasSuccessfulVerification) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "The resolution does not have a successful verification record.");
        }

        return resolution;
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }

    private String[] toArray(java.util.List<String> values) {
        if (values == null || values.isEmpty()) {
            return new String[0];
        }

        return values.stream()
                .map(String::trim)
                .toArray(String[]::new);
    }

    @Transactional
    public LearningProposalResponse updateProposal(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            UpdateLearningProposalRequest request,
            UUID authenticatedUserId,
            long expectedVersion) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project = projectRepository.findById(projectId)
                .filter(p -> p.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));

        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        ProjectMembership membership = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (membership.getRole() == ProjectRole.PROJECT_VIEWER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Project viewers cannot edit learning proposals.");
        }

        requireActiveProject(project);

        LearningProposal proposal = learningProposalRepository.findById(proposalId)
                .filter(p -> p.getOrganizationId().equals(organizationId)
                        && p.getProjectId().equals(projectId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning proposal not found."));

        if (!proposal.getProposerId().equals(authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the original proposer can edit this proposal.");
        }

        if (proposal.getVersion() != expectedVersion) {
            throw new ResponseStatusException(
                    HttpStatus.PRECONDITION_FAILED,
                    "The proposal has changed. Fetch its latest version before editing.");
        }

        if (proposal.getLifecycleStatus() != LearningLifecycleStatus.DRAFT
                && proposal.getLifecycleStatus() != LearningLifecycleStatus.CHANGES_REQUESTED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only draft or changes-requested proposals can be edited.");
        }

        String problem = request.problem().trim();
        String symptoms = request.symptoms().trim();
        String component = request.component().trim();
        String rootCause = request.rootCause().trim();
        String resolutionSteps = request.resolutionSteps().trim();
        String preconditions = normalizeOptional(request.preconditions());
        String verification = request.verification().trim();
        String limitations = normalizeOptional(request.limitations());
        String rollback = normalizeOptional(request.rollback());

        String[] affectedVersions = toArray(request.affectedVersions());
        String[] tags = toArray(request.tags());

        boolean unchanged = proposal.getProblem().equals(problem)
                && proposal.getSymptoms().equals(symptoms)
                && proposal.getComponent().equals(component)
                && proposal.getRootCause().equals(rootCause)
                && proposal.getResolutionSteps().equals(resolutionSteps)
                && java.util.Objects.equals(proposal.getPreconditions(), preconditions)
                && Arrays.equals(proposal.getAffectedVersions(), affectedVersions)
                && proposal.getVerification().equals(verification)
                && java.util.Objects.equals(proposal.getLimitations(), limitations)
                && java.util.Objects.equals(proposal.getRollback(), rollback)
                && Arrays.equals(proposal.getTags(), tags);

        if (unchanged) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "The update does not change any proposal content.");
        }

        proposal.updateContent(
                problem,
                symptoms,
                component,
                rootCause,
                resolutionSteps,
                preconditions,
                affectedVersions,
                verification,
                limitations,
                rollback,
                tags);

        LearningProposal updated = learningProposalRepository.saveAndFlush(proposal);

        return LearningProposalResponse.from(updated);
    }

    @Transactional
    public LearningProposalResponse submitProposal(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            UUID authenticatedUserId) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project = projectRepository.findById(projectId)
                .filter(p -> p.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));

        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        ProjectMembership membership = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (membership.getRole() == ProjectRole.PROJECT_VIEWER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Project viewers cannot submit learning proposals.");
        }

        requireActiveProject(project);

        LearningProposal proposal = learningProposalRepository.findById(proposalId)
                .filter(p -> p.getOrganizationId().equals(organizationId)
                        && p.getProjectId().equals(projectId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning proposal not found."));

        if (!proposal.getProposerId().equals(authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the original proposer can submit this proposal.");
        }

        if (proposal.getLifecycleStatus() != LearningLifecycleStatus.DRAFT) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only draft proposals can be submitted for review.");
        }

        proposal.submitForReview();

        LearningProposal submitted = learningProposalRepository.saveAndFlush(proposal);

        return LearningProposalResponse.from(submitted);
    }

    @Transactional
    public LearningProposalResponse requestChanges(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            LearningReviewRequest request,
            UUID authenticatedUserId,
            long expectedVersion) {

        return reviewProposal(
                organizationId,
                projectId,
                proposalId,
                request,
                authenticatedUserId,
                expectedVersion,
                LearningReviewAction.CHANGES_REQUESTED);
    }

    @Transactional
    public LearningProposalResponse rejectProposal(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            LearningReviewRequest request,
            UUID authenticatedUserId,
            long expectedVersion) {

        return reviewProposal(
                organizationId,
                projectId,
                proposalId,
                request,
                authenticatedUserId,
                expectedVersion,
                LearningReviewAction.REJECTED);
    }

    private LearningProposalResponse reviewProposal(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            LearningReviewRequest request,
            UUID authenticatedUserId,
            long expectedVersion,
            LearningReviewAction action) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project = projectRepository.findById(projectId)
                .filter(p -> p.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));

        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        ProjectMembership membership = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (!membership.isCanReview()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You do not have permission to review learning proposals.");
        }

        requireActiveProject(project);

        LearningProposal proposal = learningProposalRepository.findById(proposalId)
                .filter(p -> p.getOrganizationId().equals(organizationId)
                        && p.getProjectId().equals(projectId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning proposal not found."));

        if (proposal.getProposerId().equals(authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Proposers cannot review their own proposals.");
        }

        if (proposal.getVersion() != expectedVersion) {
            throw new ResponseStatusException(
                    HttpStatus.PRECONDITION_FAILED,
                    "The proposal has changed. Fetch its latest version before reviewing.");
        }

        if (proposal.getLifecycleStatus() != LearningLifecycleStatus.PENDING_REVIEW) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only proposals pending review can be reviewed.");
        }

        String comments = request.comments().trim();

        if (comments.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Review comments cannot be blank.");
        }

        if (action == LearningReviewAction.CHANGES_REQUESTED) {
            proposal.requestChanges();
        } else if (action == LearningReviewAction.REJECTED) {
            proposal.reject();
        } else {
            throw new IllegalArgumentException("Unsupported review action.");
        }

        LearningReview review = new LearningReview(
                organizationId,
                projectId,
                proposalId,
                authenticatedUserId,
                action,
                comments,
                proposal.getRevision());

        LearningProposal updated = learningProposalRepository.saveAndFlush(proposal);

        learningReviewRepository.saveAndFlush(review);

        return LearningProposalResponse.from(updated);
    }

    @Transactional
    public LearningProposalResponse approveProposal(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            LearningReviewRequest request,
            UUID authenticatedUserId,
            long expectedVersion) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project = projectRepository.findById(projectId)
                .filter(p -> p.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));

        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        ProjectMembership membership = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (!membership.isCanReview()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You do not have permission to review learning proposals.");
        }

        requireActiveProject(project);

        LearningProposal proposal = learningProposalRepository.findById(proposalId)
                .filter(p -> p.getOrganizationId().equals(organizationId)
                        && p.getProjectId().equals(projectId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning proposal not found."));

        if (proposal.getProposerId().equals(authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Proposers cannot approve their own proposals.");
        }

        if (proposal.getVersion() != expectedVersion) {
            throw new ResponseStatusException(
                    HttpStatus.PRECONDITION_FAILED,
                    "The proposal has changed. Fetch its latest version before approving.");
        }

        if (proposal.getLifecycleStatus() != LearningLifecycleStatus.PENDING_REVIEW) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only proposals pending review can be approved.");
        }

        if (!embeddingProperties.isEnabled()
                || !embeddingProperties.isConfigurationComplete()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Embedding must be enabled and fully configured before approval.");
        }

        String comments = request.comments().trim();

        if (comments.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Review comments cannot be blank.");
        }

        String embeddingModelId = embeddingProperties.getProvider().trim()
                + ":"
                + embeddingProperties.getModel().trim();

        proposal.approve(authenticatedUserId);

        LearningReview review = new LearningReview(
                organizationId,
                projectId,
                proposalId,
                authenticatedUserId,
                LearningReviewAction.APPROVED,
                comments,
                proposal.getRevision());

        OutboxEvent outboxEvent = new OutboxEvent(
                organizationId,
                projectId,
                proposalId,
                proposal.getRevision(),
                embeddingModelId);

        LearningProposal approved = learningProposalRepository.saveAndFlush(proposal);

        learningReviewRepository.saveAndFlush(review);

        outboxEventRepository.saveAndFlush(outboxEvent);

        return LearningProposalResponse.from(approved);
    }

    @Transactional
    public LearningProposalResponse revokeProposal(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            LearningReviewRequest request,
            UUID authenticatedUserId,
            long expectedVersion) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project = projectRepository.findById(projectId)
                .filter(p -> p.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));

        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        ProjectMembership membership = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (!membership.isCanReview()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You do not have permission to revoke learnings.");
        }

        requireActiveProject(project);

        LearningProposal proposal = learningProposalRepository
                .findByIdAndOrganizationIdAndProjectIdForUpdate(
                        proposalId, organizationId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning proposal not found."));

        if (proposal.getVersion() != expectedVersion) {
            throw new ResponseStatusException(
                    HttpStatus.PRECONDITION_FAILED,
                    "The proposal has changed. Fetch its latest version before revoking.");
        }

        if (proposal.getLifecycleStatus() != LearningLifecycleStatus.APPROVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only approved learnings can be revoked.");
        }

        String reason = request.comments().trim();

        if (reason.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Revocation reason cannot be blank.");
        }

        proposal.revoke(authenticatedUserId, reason);

        LearningReview review = new LearningReview(
                organizationId,
                projectId,
                proposalId,
                authenticatedUserId,
                LearningReviewAction.REVOKED,
                reason,
                proposal.getRevision());

        LearningProposal revoked = learningProposalRepository.saveAndFlush(proposal);
        learningReviewRepository.saveAndFlush(review);

        return LearningProposalResponse.from(revoked);
    }

    @Transactional
    public LearningProposalResponse retryIndexing(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            UUID authenticatedUserId,
            long expectedVersion) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project = projectRepository.findById(projectId)
                .filter(p -> p.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));

        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        ProjectMembership membership = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (!membership.isCanReview()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You do not have permission to retry knowledge indexing.");
        }

        requireActiveProject(project);

        if (!embeddingProperties.isEnabled()
                || !embeddingProperties.isConfigurationComplete()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Embedding must be enabled and fully configured before retrying indexing.");
        }

        LearningProposal proposal = learningProposalRepository
                .findByIdAndOrganizationIdAndProjectIdForUpdate(
                        proposalId, organizationId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning proposal not found."));

        if (proposal.getVersion() != expectedVersion) {
            throw new ResponseStatusException(
                    HttpStatus.PRECONDITION_FAILED,
                    "The proposal has changed. Fetch its latest version before retrying indexing.");
        }

        if (proposal.getLifecycleStatus() != LearningLifecycleStatus.APPROVED
                || proposal.getIndexingStatus() != com.neversolvetwice.knowledge.entity.LearningIndexingStatus.FAILED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only approved learnings with failed indexing can be retried.");
        }

        String embeddingModelId = embeddingProperties.getProvider().trim()
                + ":"
                + embeddingProperties.getModel().trim();

        OutboxEvent event = outboxEventRepository
                .findIndexEventForUpdate(
                        organizationId,
                        projectId,
                        proposalId,
                        proposal.getRevision(),
                        embeddingModelId)
                .orElse(null);

        if (event == null) {
            event = new OutboxEvent(
                    organizationId,
                    projectId,
                    proposalId,
                    proposal.getRevision(),
                    embeddingModelId);
        } else if (event.getDeadLetteredAt() != null && event.getProcessedAt() == null) {
            event.resetForRetry(java.time.Instant.now());
        } else {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "The indexing event is not in a dead-lettered state.");
        }

        proposal.retryIndexing(proposal.getRevision());

        LearningProposal retried = learningProposalRepository.saveAndFlush(proposal);
        outboxEventRepository.saveAndFlush(event);

        return LearningProposalResponse.from(retried);
    }

    @Transactional
    public LearningProposalResponse reindexApprovedLearning(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            UUID authenticatedUserId,
            long expectedVersion) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project = projectRepository.findById(projectId)
                .filter(p -> p.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));

        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        ProjectMembership membership = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (!membership.isCanReview()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You do not have permission to re-index learnings.");
        }

        requireActiveProject(project);

        if (!embeddingProperties.isEnabled()
                || !embeddingProperties.isConfigurationComplete()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Embedding must be enabled and fully configured before re-indexing.");
        }

        LearningProposal proposal = learningProposalRepository
                .findByIdAndOrganizationIdAndProjectIdForUpdate(
                        proposalId, organizationId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning proposal not found."));

        if (proposal.getVersion() != expectedVersion) {
            throw new ResponseStatusException(
                    HttpStatus.PRECONDITION_FAILED,
                    "The proposal has changed. Fetch its latest version before re-indexing.");
        }

        if (proposal.getLifecycleStatus() != LearningLifecycleStatus.APPROVED
                || (proposal.getIndexingStatus() != com.neversolvetwice.knowledge.entity.LearningIndexingStatus.INDEXED
                        && proposal.getIndexingStatus() != com.neversolvetwice.knowledge.entity.LearningIndexingStatus.FAILED)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only approved learnings that are indexed or failed can be re-indexed.");
        }

        String embeddingModelId = embeddingProperties.getProvider().trim()
                + ":"
                + embeddingProperties.getModel().trim();

        OutboxEvent event = outboxEventRepository
                .findIndexEventForUpdate(
                        organizationId,
                        projectId,
                        proposalId,
                        proposal.getRevision(),
                        embeddingModelId)
                .orElse(null);

        if (event == null) {
            event = new OutboxEvent(
                    organizationId,
                    projectId,
                    proposalId,
                    proposal.getRevision(),
                    embeddingModelId,
                    java.util.Map.of("reindex", true));
        } else if (event.getDeadLetteredAt() != null && event.getProcessedAt() == null) {
            event.resetForRetry(java.time.Instant.now());
        } else {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An indexing event already exists for the current embedding model and revision.");
        }

        proposal.requestReindex(proposal.getRevision());

        LearningProposal saved = learningProposalRepository.saveAndFlush(proposal);
        outboxEventRepository.saveAndFlush(event);

        return LearningProposalResponse.from(saved);
    }

    @Transactional
    public LearningProposalResponse supersedeProposal(
            UUID organizationId,
            UUID projectId,
            UUID oldLearningId,
            SupersedeLearningProposalRequest request,
            UUID authenticatedUserId,
            long expectedVersion) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project = projectRepository.findById(projectId)
                .filter(p -> p.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));

        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        ProjectMembership membership = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (!membership.isCanReview()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You do not have permission to supersede learnings.");
        }

        requireActiveProject(project);

        UUID replacementLearningId = request.replacementLearningId();

        if (oldLearningId.equals(replacementLearningId)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A learning cannot supersede itself.");
        }

        String comments = request.comments().trim();

        if (comments.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Supersession comments cannot be blank.");
        }

        // Lock both rows in deterministic UUID order to avoid deadlocks
        // under concurrent A->B and B->A requests.
        UUID firstId = oldLearningId.compareTo(replacementLearningId) < 0
                ? oldLearningId
                : replacementLearningId;
        UUID secondId = firstId.equals(oldLearningId)
                ? replacementLearningId
                : oldLearningId;

        LearningProposal first = learningProposalRepository
                .findByIdAndOrganizationIdAndProjectIdForUpdate(
                        firstId, organizationId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        firstId.equals(oldLearningId)
                                ? "Learning proposal not found."
                                : "Replacement learning not found."));

        LearningProposal second = learningProposalRepository
                .findByIdAndOrganizationIdAndProjectIdForUpdate(
                        secondId, organizationId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        secondId.equals(oldLearningId)
                                ? "Learning proposal not found."
                                : "Replacement learning not found."));

        LearningProposal oldProposal = firstId.equals(oldLearningId) ? first : second;
        LearningProposal replacement = firstId.equals(oldLearningId) ? second : first;

        if (oldProposal.getVersion() != expectedVersion) {
            throw new ResponseStatusException(
                    HttpStatus.PRECONDITION_FAILED,
                    "The proposal has changed. Fetch its latest version before superseding.");
        }

        if (oldProposal.getLifecycleStatus() != LearningLifecycleStatus.APPROVED
                || oldProposal.getSupersededByLearningId() != null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only active approved learnings can be superseded.");
        }

        if (replacement.getLifecycleStatus() != LearningLifecycleStatus.APPROVED
                || replacement.getSupersededByLearningId() != null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Replacement learning must be an active approved learning.");
        }

        if (replacement.getSupersedesLearningId() != null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Replacement learning already supersedes another learning.");
        }

        if (replacement.getIndexingStatus() != LearningIndexingStatus.INDEXED
                || replacement.getApprovedRevision() == null
                || replacement.getRevision() != replacement.getApprovedRevision()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Replacement learning must be indexed at its approved revision before superseding.");
        }

        Integer indexedRevision = knowledgeEmbeddingRepository
                .findIndexedRevision(replacementLearningId, organizationId, projectId)
                .orElse(null);

        if (indexedRevision == null
                || !indexedRevision.equals(replacement.getApprovedRevision())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Replacement learning embedding is missing or does not match its approved revision.");
        }

        ensureNoSupersessionCycle(organizationId, projectId, oldProposal, replacementLearningId);

        oldProposal.markSuperseded(replacementLearningId);
        replacement.markSupersedes(oldLearningId);

        LearningReview review = new LearningReview(
                organizationId,
                projectId,
                oldLearningId,
                authenticatedUserId,
                LearningReviewAction.SUPERSEDED,
                comments,
                oldProposal.getRevision());

        LearningProposal superseded = learningProposalRepository.saveAndFlush(oldProposal);
        learningProposalRepository.saveAndFlush(replacement);
        learningReviewRepository.saveAndFlush(review);

        return LearningProposalResponse.from(superseded);
    }

    private void ensureNoSupersessionCycle(
            UUID organizationId,
            UUID projectId,
            LearningProposal oldProposal,
            UUID replacementLearningId) {

        java.util.Set<UUID> visited = new java.util.HashSet<>();
        visited.add(oldProposal.getId());

        UUID cursor = oldProposal.getSupersedesLearningId();

        while (cursor != null) {
            if (cursor.equals(replacementLearningId)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Superseding this learning would create a supersession cycle.");
            }

            if (!visited.add(cursor)) {
                break;
            }

            cursor = learningProposalRepository
                    .findByIdAndOrganizationIdAndProjectId(cursor, organizationId, projectId)
                    .map(LearningProposal::getSupersedesLearningId)
                    .orElse(null);
        }
    }

    @Transactional(readOnly = true)
    public Page<LearningProposalResponse> getProposals(
            UUID organizationId,
            UUID projectId,
            UUID authenticatedUserId,
            int page,
            int size,
            boolean eligibleForSupersede) {

        authorizeProposalReadAccess(organizationId, projectId, authenticatedUserId);

        Pageable pageable = PaginationUtils.createPageable(
                page,
                size,
                PaginationUtils.CREATED_AT_DESC_ID_DESC);

        Page<LearningProposal> proposals = eligibleForSupersede
                ? learningProposalRepository
                        .findEligibleReplacementsByOrganizationIdAndProjectId(
                                organizationId,
                                projectId,
                                pageable)
                : learningProposalRepository
                        .findAllByOrganizationIdAndProjectId(
                                organizationId,
                                projectId,
                                pageable);

        return proposals.map(LearningProposalResponse::from);
    }

    @Transactional(readOnly = true)
    public LearningProposalResponse getProposal(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            UUID authenticatedUserId) {

        authorizeProposalReadAccess(organizationId, projectId, authenticatedUserId);

        LearningProposal proposal = learningProposalRepository
                .findByIdAndOrganizationIdAndProjectId(
                        proposalId,
                        organizationId,
                        projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning proposal not found."));

        return LearningProposalResponse.from(proposal);
    }

    @Transactional(readOnly = true)
    public List<LearningReviewResponse> getReviewHistory(
            UUID organizationId,
            UUID projectId,
            UUID proposalId,
            UUID authenticatedUserId) {

        authorizeProposalReadAccess(organizationId, projectId, authenticatedUserId);

        learningProposalRepository.findById(proposalId)
                .filter(proposal -> proposal.getOrganizationId().equals(organizationId)
                        && proposal.getProjectId().equals(projectId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Learning proposal not found."));

        return learningReviewRepository
                .findAllByLearningIdAndProjectIdAndOrganizationIdOrderByCreatedAtDesc(
                        proposalId,
                        projectId,
                        organizationId)
                .stream()
                .map(LearningReviewResponse::from)
                .toList();
    }

    private void authorizeProposalReadAccess(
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

        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        projectMembershipRepository.findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));
    }
}