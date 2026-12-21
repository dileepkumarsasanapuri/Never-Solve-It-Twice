package com.neversolvetwice.project.service;

import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.project.dto.ProjectSummaryResponse;
import com.neversolvetwice.project.entity.Project;
import com.neversolvetwice.project.entity.ProjectMembership;
import com.neversolvetwice.project.repository.ProjectMembershipRepository;
import com.neversolvetwice.project.repository.ProjectRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class ProjectQueryService {

    private final OrganizationMembershipRepository organizationMembershipRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository projectMembershipRepository;

    public ProjectQueryService(
            OrganizationMembershipRepository organizationMembershipRepository,
            ProjectRepository projectRepository,
            ProjectMembershipRepository projectMembershipRepository) {

        this.organizationMembershipRepository = organizationMembershipRepository;
        this.projectRepository = projectRepository;
        this.projectMembershipRepository = projectMembershipRepository;
    }

    @Transactional(readOnly = true)
    public List<ProjectSummaryResponse> getProjectsForUser(
            UUID organizationId,
            UUID userId) {

        // 1. Verify organization membership.
        if (!organizationMembershipRepository
                .existsByOrganizationIdAndUserId(organizationId, userId)) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not a member of this organization.");
        }

        // 2. Retrieve active projects in the organization.
        List<Project> projects = projectRepository.findAllByOrganizationIdAndStatus(
                organizationId,
                com.neversolvetwice.project.entity.ProjectStatus.ACTIVE);

        // 3. Return only projects where the user has project membership.
        return projects.stream()
                .flatMap(project -> projectMembershipRepository
                        .findByProjectIdAndUserId(project.getId(), userId)
                        .stream()
                        .map(membership -> new ProjectSummaryResponse(
                                project.getId(),
                                project.getOrganizationId(),
                                project.getName(),
                                project.getSlug(),
                                project.getDescription(),
                                membership.getRole(),
                                membership.isCanReview(),
                                project.getStatus(),
                                project.getCreatedAt())))
                .toList();
    }
}