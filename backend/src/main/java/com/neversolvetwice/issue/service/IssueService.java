
package com.neversolvetwice.issue.service;

import com.neversolvetwice.common.util.PaginationUtils;
import com.neversolvetwice.issue.dto.CreateIssueRequest;
import com.neversolvetwice.issue.dto.IssueResponse;
import com.neversolvetwice.issue.entity.Issue;
import com.neversolvetwice.issue.repository.IssueRepository;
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

import java.util.UUID;

@Service
public class IssueService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository organizationMembershipRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository projectMembershipRepository;
    private final IssueRepository issueRepository;

    public IssueService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository organizationMembershipRepository,
            ProjectRepository projectRepository,
            ProjectMembershipRepository projectMembershipRepository,
            IssueRepository issueRepository) {

        this.organizationRepository = organizationRepository;
        this.organizationMembershipRepository = organizationMembershipRepository;
        this.projectRepository = projectRepository;
        this.projectMembershipRepository = projectMembershipRepository;
        this.issueRepository = issueRepository;
    }

    @Transactional
    public IssueResponse createIssue(
            UUID organizationId,
            UUID projectId,
            CreateIssueRequest request,
            UUID authenticatedUserId) {

        Project project = authorizeProjectWriteAccess(
                organizationId,
                projectId,
                authenticatedUserId);

        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot create issues in an archived project.");
        }

        Issue issue = new Issue(
                organizationId,
                projectId,
                authenticatedUserId,
                request.title().trim(),
                request.description().trim(),
                normalizeOptional(request.component()),
                normalizeOptional(request.errorSignature()),
                normalizeOptional(request.environment()),
                normalizeOptional(request.affectedVersion()));

        issue = issueRepository.saveAndFlush(issue);

        return toResponse(issue);
    }

    @Transactional(readOnly = true)
    public Page<IssueResponse> getProjectIssues(
            UUID organizationId,
            UUID projectId,
            UUID authenticatedUserId,
            int page,
            int size) {

        authorizeProjectAccess(
                organizationId,
                projectId,
                authenticatedUserId);

        Pageable pageable = PaginationUtils.createPageable(
                page,
                size,
                PaginationUtils.CREATED_AT_DESC_ID_DESC);

        return issueRepository
                .findAllByProjectIdAndOrganizationId(
                        projectId,
                        organizationId,
                        pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public IssueResponse getIssue(
            UUID organizationId,
            UUID projectId,
            UUID issueId,
            UUID authenticatedUserId) {

        authorizeProjectAccess(
                organizationId,
                projectId,
                authenticatedUserId);

        Issue issue = issueRepository
                .findByIdAndProjectIdAndOrganizationId(
                        issueId,
                        projectId,
                        organizationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Issue not found."));

        return toResponse(issue);
    }

    private Project authorizeProjectWriteAccess(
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
                    "Project viewers cannot create issues.");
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

        return project;
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }

    private IssueResponse toResponse(Issue issue) {
        return new IssueResponse(
                issue.getId(),
                issue.getOrganizationId(),
                issue.getProjectId(),
                issue.getCreatedBy(),
                issue.getTitle(),
                issue.getDescription(),
                issue.getComponent(),
                issue.getErrorSignature(),
                issue.getEnvironment(),
                issue.getAffectedVersion(),
                issue.getStatus(),
                issue.getVersion(),
                issue.getCreatedAt(),
                issue.getUpdatedAt());
    }
}
