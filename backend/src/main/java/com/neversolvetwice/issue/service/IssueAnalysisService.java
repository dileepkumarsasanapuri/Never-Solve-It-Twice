
package com.neversolvetwice.issue.service;

import com.neversolvetwice.issue.dto.IssueAnalysisResponse;
import com.neversolvetwice.issue.entity.Issue;
import com.neversolvetwice.issue.entity.IssueAnalysis;
import com.neversolvetwice.issue.entity.IssueAnalysisStatus;
import com.neversolvetwice.issue.repository.IssueAnalysisRepository;
import com.neversolvetwice.issue.repository.IssueRepository;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;
import com.neversolvetwice.project.entity.Project;
import com.neversolvetwice.project.entity.ProjectMembership;
import com.neversolvetwice.project.entity.ProjectRole;
import com.neversolvetwice.project.entity.ProjectStatus;
import com.neversolvetwice.project.repository.ProjectMembershipRepository;
import com.neversolvetwice.project.repository.ProjectRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class IssueAnalysisService {

    private static final List<IssueAnalysisStatus> ACTIVE_STATUSES = List.of(
            IssueAnalysisStatus.QUEUED,
            IssueAnalysisStatus.PROCESSING);

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository organizationMembershipRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository projectMembershipRepository;
    private final IssueRepository issueRepository;
    private final IssueAnalysisRepository issueAnalysisRepository;

    public IssueAnalysisService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository organizationMembershipRepository,
            ProjectRepository projectRepository,
            ProjectMembershipRepository projectMembershipRepository,
            IssueRepository issueRepository,
            IssueAnalysisRepository issueAnalysisRepository) {

        this.organizationRepository = organizationRepository;
        this.organizationMembershipRepository = organizationMembershipRepository;
        this.projectRepository = projectRepository;
        this.projectMembershipRepository = projectMembershipRepository;
        this.issueRepository = issueRepository;
        this.issueAnalysisRepository = issueAnalysisRepository;
    }

    @Transactional
    public IssueAnalysisResponse requestAnalysis(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID authenticatedUserId) {

        // Serialize analysis requests within the project.
        Project project = authorizeProjectAccess(
                organizationId,
                projectId,
                authenticatedUserId,
                true,
                true);

        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot request analysis in an archived project.");
        }

        findIssue(organizationId, projectId, issueId);

        boolean activeAnalysisExists = issueAnalysisRepository
                .existsByOrganizationIdAndProjectIdAndIssueIdAndStatusIn(
                        organizationId,
                        projectId,
                        issueId,
                        ACTIVE_STATUSES);

        if (activeAnalysisExists) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An active analysis already exists for this issue.");
        }

        int nextAttemptNumber = issueAnalysisRepository
                .findTopByOrganizationIdAndProjectIdAndIssueIdOrderByAttemptNumberDesc(
                        organizationId,
                        projectId,
                        issueId)
                .map(analysis -> analysis.getAttemptNumber() + 1)
                .orElse(1);

        IssueAnalysis analysis = new IssueAnalysis(
                organizationId,
                projectId,
                issueId,
                authenticatedUserId,
                nextAttemptNumber);

        analysis = issueAnalysisRepository.saveAndFlush(analysis);

        return toResponse(analysis);
    }

    @Transactional(readOnly = true)
    public List<IssueAnalysisResponse> getAnalysisHistory(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID authenticatedUserId) {

        authorizeProjectAccess(
                organizationId,
                projectId,
                authenticatedUserId,
                false,
                false);

        findIssue(organizationId, projectId, issueId);

        return issueAnalysisRepository
                .findAllByOrganizationIdAndProjectIdAndIssueIdOrderByAttemptNumberDesc(
                        organizationId,
                        projectId,
                        issueId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public IssueAnalysisResponse getAnalysis(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID analysisId,
            UUID authenticatedUserId) {

        authorizeProjectAccess(
                organizationId,
                projectId,
                authenticatedUserId,
                false,
                false);

        findIssue(organizationId, projectId, issueId);

        IssueAnalysis analysis = issueAnalysisRepository
                .findByIdAndIssueIdAndProjectIdAndOrganizationId(
                        analysisId,
                        issueId,
                        projectId,
                        organizationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Issue analysis not found."));

        return toResponse(analysis);
    }

    private Project authorizeProjectAccess(
            UUID organizationId,
            UUID projectId,
            UUID authenticatedUserId,
            boolean lockProject,
            boolean requireWriteAccess) {

        if (!organizationRepository.existsById(organizationId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Organization not found.");
        }

        Project project;

        if (lockProject) {
            project = projectRepository.findByIdForUpdate(projectId)
                    .filter(p -> p.getOrganizationId().equals(organizationId))
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Project not found."));
        } else {
            project = projectRepository.findById(projectId)
                    .filter(p -> p.getOrganizationId().equals(organizationId))
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Project not found."));
        }

        boolean isOrganizationMember = organizationMembershipRepository
                .existsByOrganizationIdAndUserId(
                        organizationId,
                        authenticatedUserId);

        if (!isOrganizationMember) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        if (requireWriteAccess) {
            ProjectMembership membership = projectMembershipRepository
                    .findByProjectIdAndUserId(projectId, authenticatedUserId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.FORBIDDEN,
                            "You are not a member of this project."));

            if (membership.getRole() == ProjectRole.PROJECT_VIEWER) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Project viewers cannot request issue analyses.");
            }
        } else {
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

        return project;
    }

    private Issue findIssue(
            UUID organizationId,
            UUID projectId,
            UUID issueId) {

        return issueRepository
                .findByIdAndProjectIdAndOrganizationId(
                        issueId,
                        projectId,
                        organizationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Issue not found."));
    }

    private IssueAnalysisResponse toResponse(IssueAnalysis analysis) {

        return new IssueAnalysisResponse(
                analysis.getId(),
                analysis.getOrganizationId(),
                analysis.getProjectId(),
                analysis.getIssueId(),
                analysis.getRequestedBy(),
                analysis.getStatus(),
                analysis.getAttemptNumber(),
                analysis.getProvider(),
                analysis.getModel(),
                analysis.getResult(),
                analysis.getErrorCode(),
                analysis.getErrorMessage(),
                analysis.getStartedAt(),
                analysis.getCompletedAt(),
                analysis.getVersion(),
                analysis.getCreatedAt(),
                analysis.getUpdatedAt());
    }
}
