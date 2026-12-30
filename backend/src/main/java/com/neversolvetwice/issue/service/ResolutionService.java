
package com.neversolvetwice.issue.service;

import com.neversolvetwice.common.util.PaginationUtils;
import com.neversolvetwice.issue.dto.CreateResolutionRequest;
import com.neversolvetwice.issue.dto.ResolutionResponse;
import com.neversolvetwice.issue.dto.SubmitVerificationRequest;
import com.neversolvetwice.issue.dto.VerificationResponse;
import com.neversolvetwice.issue.entity.Issue;
import com.neversolvetwice.issue.entity.IssueStatus;
import com.neversolvetwice.issue.entity.Resolution;
import com.neversolvetwice.issue.entity.ResolutionStatus;
import com.neversolvetwice.issue.entity.VerificationOutcome;
import com.neversolvetwice.issue.entity.VerificationRecord;
import com.neversolvetwice.issue.repository.IssueRepository;
import com.neversolvetwice.issue.repository.ResolutionRepository;
import com.neversolvetwice.issue.repository.VerificationRecordRepository;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;
import com.neversolvetwice.project.entity.Project;
import com.neversolvetwice.project.entity.ProjectMembership;
import com.neversolvetwice.project.entity.ProjectRole;
import com.neversolvetwice.project.entity.ProjectStatus;
import com.neversolvetwice.project.repository.ProjectMembershipRepository;
import com.neversolvetwice.project.repository.ProjectRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class ResolutionService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository organizationMembershipRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository projectMembershipRepository;
    private final IssueRepository issueRepository;
    private final ResolutionRepository resolutionRepository;
    private final VerificationRecordRepository verificationRecordRepository;

    public ResolutionService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository organizationMembershipRepository,
            ProjectRepository projectRepository,
            ProjectMembershipRepository projectMembershipRepository,
            IssueRepository issueRepository,
            ResolutionRepository resolutionRepository,
            VerificationRecordRepository verificationRecordRepository) {

        this.organizationRepository = organizationRepository;
        this.organizationMembershipRepository = organizationMembershipRepository;
        this.projectRepository = projectRepository;
        this.projectMembershipRepository = projectMembershipRepository;
        this.issueRepository = issueRepository;
        this.resolutionRepository = resolutionRepository;
        this.verificationRecordRepository = verificationRecordRepository;
    }

    @Transactional
    public ResolutionResponse createResolution(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            CreateResolutionRequest request,
            UUID authenticatedUserId) {

        Project project = authorizeProjectWriteAccess(
                organizationId,
                projectId,
                authenticatedUserId,
                "Project viewers cannot record resolutions.");

        requireActiveProject(project);

        Issue issue = findIssue(organizationId, projectId, issueId);

        Resolution resolution = new Resolution(
                organizationId,
                projectId,
                issue.getId(),
                authenticatedUserId,
                request.changeSummary().trim(),
                request.resolutionSteps().trim());

        resolution = resolutionRepository.saveAndFlush(resolution);

        return toResponse(resolution);
    }

    @Transactional(readOnly = true)
    public Page<ResolutionResponse> getIssueResolutions(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID authenticatedUserId,
            int page,
            int size) {

        authorizeProjectAccess(
                organizationId, projectId, authenticatedUserId);

        findIssue(organizationId, projectId, issueId);

        Pageable pageable = PaginationUtils.createPageable(
                page,
                size,
                PaginationUtils.CREATED_AT_DESC_ID_DESC);

        return resolutionRepository
                .findAllByIssueIdAndProjectIdAndOrganizationId(
                        issueId, projectId, organizationId, pageable)
                .map(this::toResponse);
    }

    @Transactional
    public ResolutionResponse submitForVerification(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID resolutionId,
            UUID authenticatedUserId) {

        Project project = authorizeProjectWriteAccess(
                organizationId,
                projectId,
                authenticatedUserId,
                "Project viewers cannot submit resolutions for verification.");

        requireActiveProject(project);

        Resolution resolution = findResolution(
                organizationId, projectId, issueId, resolutionId);

        if (resolution.getStatus() != ResolutionStatus.RECORDED
                && resolution.getStatus() != ResolutionStatus.VERIFICATION_FAILED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only recorded or failed resolutions can be submitted for verification.");
        }

        resolution.transitionTo(ResolutionStatus.PENDING_VERIFICATION);

        return toResponse(resolution);
    }

    @Transactional
    public ResolutionResponse verifyResolution(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID resolutionId,
            SubmitVerificationRequest request,
            UUID authenticatedUserId) {

        Project project = authorizeProjectAccess(
                organizationId, projectId, authenticatedUserId);

        requireActiveProject(project);

        ProjectMembership reviewer = projectMembershipRepository
                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "You are not a member of this project."));

        if (!reviewer.isCanReview()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You do not have permission to review resolutions.");
        }

        Resolution resolution = findResolutionForVerification(
                organizationId, projectId, issueId, resolutionId);

        if (resolution.getAuthorId().equals(authenticatedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You cannot verify your own resolution.");
        }

        if (resolution.getStatus() != ResolutionStatus.PENDING_VERIFICATION) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "The resolution is not awaiting verification.");
        }

        VerificationRecord record = new VerificationRecord(
                organizationId,
                projectId,
                resolutionId,
                authenticatedUserId,
                request.method().trim(),
                request.outcome(),
                request.evidenceSummary().trim(),
                normalizeOptional(request.evidenceReference()));

        verificationRecordRepository.save(record);

        if (request.outcome() == VerificationOutcome.SUCCESS) {
            resolution.transitionTo(ResolutionStatus.VERIFIED);
            updateIssueAfterSuccessfulVerification(
                    organizationId,
                    projectId,
                    resolution.getIssueId());
        } else {
            resolution.transitionTo(ResolutionStatus.VERIFICATION_FAILED);
        }

        return toResponse(resolution);
    }

    @Transactional(readOnly = true)
    public List<VerificationResponse> getVerifications(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID resolutionId,
            UUID authenticatedUserId) {

        authorizeProjectAccess(
                organizationId, projectId, authenticatedUserId);

        findResolution(organizationId, projectId, issueId, resolutionId);

        return verificationRecordRepository
                .findAllByResolutionIdAndProjectIdAndOrganizationIdOrderByVerifiedAtDesc(
                        resolutionId, projectId, organizationId)
                .stream()
                .map(this::toVerificationResponse)
                .toList();
    }

    private void updateIssueAfterSuccessfulVerification(
            UUID organizationId,
            UUID projectId,
            UUID issueId) {

        Issue issue = findIssue(organizationId, projectId, issueId);

        IssueStatus currentStatus = issue.getStatus();

        if (currentStatus == IssueStatus.OPEN
                || currentStatus == IssueStatus.REOPENED
                || currentStatus == IssueStatus.ANALYZING) {

            issue.transitionTo(IssueStatus.RESOLVED);
        }
    }

    private void requireActiveProject(Project project) {
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This operation is not allowed in an archived project.");
        }
    }

    private Issue findIssue(
            UUID organizationId,
            UUID projectId,
            UUID issueId) {

        return issueRepository
                .findByIdAndProjectIdAndOrganizationId(
                        issueId, projectId, organizationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Issue not found."));
    }

    private Resolution findResolution(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID resolutionId) {

        return resolutionRepository.findById(resolutionId)
                .filter(resolution -> resolution.getOrganizationId().equals(organizationId)
                        && resolution.getProjectId().equals(projectId)
                        && resolution.getIssueId().equals(issueId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Resolution not found."));
    }

    private Resolution findResolutionForVerification(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID resolutionId) {

        return resolutionRepository
                .findForVerificationByIdAndIssueIdAndProjectIdAndOrganizationId(
                        resolutionId,
                        issueId,
                        projectId,
                        organizationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Resolution not found."));
    }

    private Project authorizeProjectWriteAccess(
            UUID organizationId,
            UUID projectId,
            UUID authenticatedUserId,
            String viewerErrorMessage) {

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
                        organizationId, authenticatedUserId);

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
                    viewerErrorMessage);
        }

        return project;
    }

    private Project authorizeProjectAccess(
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
                        organizationId, authenticatedUserId);

        if (!isOrganizationMember) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        boolean isProjectMember = projectMembershipRepository.existsByProjectIdAndUserId(
                projectId, authenticatedUserId);

        if (!isProjectMember) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this project.");
        }

        return project;
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }

    private ResolutionResponse toResponse(Resolution resolution) {
        return new ResolutionResponse(
                resolution.getId(),
                resolution.getOrganizationId(),
                resolution.getProjectId(),
                resolution.getIssueId(),
                resolution.getAuthorId(),
                resolution.getChangeSummary(),
                resolution.getResolutionSteps(),
                resolution.getStatus(),
                resolution.getVersion(),
                resolution.getCreatedAt(),
                resolution.getUpdatedAt());
    }

    private VerificationResponse toVerificationResponse(
            VerificationRecord record) {

        return new VerificationResponse(
                record.getId(),
                record.getOrganizationId(),
                record.getProjectId(),
                record.getResolutionId(),
                record.getVerifierId(),
                record.getMethod(),
                record.getOutcome(),
                record.getEvidenceSummary(),
                record.getEvidenceReference(),
                record.getVerifiedAt(),
                record.getCreatedAt());
    }
}
