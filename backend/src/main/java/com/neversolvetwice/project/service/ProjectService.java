
package com.neversolvetwice.project.service;

import com.neversolvetwice.identity.entity.User;
import com.neversolvetwice.identity.entity.UserStatus;
import com.neversolvetwice.identity.repository.UserRepository;
import com.neversolvetwice.organization.entity.OrganizationMembership;
import com.neversolvetwice.organization.entity.OrganizationRole;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;
import com.neversolvetwice.project.dto.AddProjectMemberRequest;
import com.neversolvetwice.project.dto.CreateProjectRequest;
import com.neversolvetwice.project.dto.ProjectMemberResponse;
import com.neversolvetwice.project.dto.ProjectResponse;
import com.neversolvetwice.project.dto.UpdateProjectMemberRequest;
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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ProjectService {

        private final OrganizationRepository organizationRepository;
        private final OrganizationMembershipRepository organizationMembershipRepository;
        private final ProjectRepository projectRepository;
        private final ProjectMembershipRepository projectMembershipRepository;
        private final UserRepository userRepository;

        public ProjectService(
                        OrganizationRepository organizationRepository,
                        OrganizationMembershipRepository organizationMembershipRepository,
                        ProjectRepository projectRepository,
                        ProjectMembershipRepository projectMembershipRepository,
                        UserRepository userRepository) {

                this.organizationRepository = organizationRepository;
                this.organizationMembershipRepository = organizationMembershipRepository;
                this.projectRepository = projectRepository;
                this.projectMembershipRepository = projectMembershipRepository;
                this.userRepository = userRepository;
        }

        @Transactional
        public ProjectResponse createProject(
                        UUID organizationId,
                        CreateProjectRequest request,
                        UUID authenticatedUserId) {

                if (!organizationRepository.existsById(organizationId)) {
                        throw new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Organization not found.");
                }

                OrganizationMembership membership = organizationMembershipRepository
                                .findByOrganizationIdAndUserId(
                                                organizationId,
                                                authenticatedUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.FORBIDDEN,
                                                "You are not a member of this organization."));

                OrganizationRole role = membership.getRole();

                if (role != OrganizationRole.ORG_OWNER
                                && role != OrganizationRole.ORG_ADMIN) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "You do not have permission to create projects.");
                }

                if (projectRepository.existsByOrganizationIdAndSlug(
                                organizationId,
                                request.slug())) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Project slug is already taken within this organization.");
                }

                Project project = new Project(
                                organizationId,
                                request.name().trim(),
                                request.slug(),
                                request.description() == null
                                                ? null
                                                : request.description().trim(),
                                authenticatedUserId);

                project = projectRepository.saveAndFlush(project);

                ProjectMembership projectMembership = new ProjectMembership(
                                project.getId(),
                                authenticatedUserId,
                                ProjectRole.PROJECT_MAINTAINER,
                                true);

                projectMembershipRepository.save(projectMembership);

                return new ProjectResponse(
                                project.getId(),
                                project.getOrganizationId(),
                                project.getName(),
                                project.getSlug(),
                                project.getDescription(),
                                project.getCreatedBy(),
                                project.getStatus(),
                                project.getCreatedAt());
        }

        @Transactional
        public ProjectMemberResponse addProjectMember(
                        UUID organizationId,
                        UUID projectId,
                        AddProjectMemberRequest request,
                        UUID authenticatedUserId) {

                // 1. Verify organization exists.
                if (!organizationRepository.existsById(organizationId)) {
                        throw new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Organization not found.");
                }

                // 2. Verify project belongs to this organization.
                Project project = projectRepository.findById(projectId)
                                .filter(p -> p.getOrganizationId().equals(organizationId))
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Project not found."));

                // 3. Only active projects can receive new members.
                if (project.getStatus() != ProjectStatus.ACTIVE) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Cannot add members to an archived project.");
                }

                // 4. Find caller's organization membership.
                OrganizationMembership organizationMembership = organizationMembershipRepository
                                .findByOrganizationIdAndUserId(
                                                organizationId,
                                                authenticatedUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.FORBIDDEN,
                                                "You are not a member of this organization."));

                OrganizationRole organizationRole = organizationMembership.getRole();

                boolean isOrganizationAdmin = organizationRole == OrganizationRole.ORG_OWNER
                                || organizationRole == OrganizationRole.ORG_ADMIN;

                // 5. Check project maintainer permission.
                boolean isProjectMaintainer = projectMembershipRepository
                                .findByProjectIdAndUserId(
                                                projectId,
                                                authenticatedUserId)
                                .map(membership -> membership.getRole() == ProjectRole.PROJECT_MAINTAINER)
                                .orElse(false);

                if (!isOrganizationAdmin && !isProjectMaintainer) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "You do not have permission to manage project members.");
                }

                // 6. Only organization owners/admins can grant review permission.
                if (request.canReview() && !isOrganizationAdmin) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Only organization owners and admins can grant review permission.");
                }

                // 7. A viewer cannot be a reviewer.
                if (request.role() == ProjectRole.PROJECT_VIEWER
                                && request.canReview()) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Project viewers cannot have review permission.");
                }

                // 8. Normalize email and find target user.
                String normalizedEmail = request.email()
                                .trim()
                                .toLowerCase(Locale.ROOT);

                User targetUser = userRepository.findByEmail(normalizedEmail)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "User not found."));

                // 9. Reject disabled accounts.
                if (targetUser.getStatus() != UserStatus.ACTIVE) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Cannot add a disabled user to a project.");
                }

                // 10. Target user must belong to the organization.
                if (!organizationMembershipRepository
                                .existsByOrganizationIdAndUserId(
                                                organizationId,
                                                targetUser.getId())) {

                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "User must belong to the organization before joining its projects.");
                }

                // 11. Prevent duplicate project membership.
                if (projectMembershipRepository.existsByProjectIdAndUserId(
                                projectId,
                                targetUser.getId())) {

                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "User is already a member of this project.");
                }

                // 12. Create membership.
                ProjectMembership membership = new ProjectMembership(
                                projectId,
                                targetUser.getId(),
                                request.role(),
                                request.canReview());

                membership = projectMembershipRepository.saveAndFlush(membership);

                // 13. Return safe response.
                return new ProjectMemberResponse(
                                membership.getProjectId(),
                                targetUser.getId(),
                                targetUser.getEmail(),
                                membership.getRole(),
                                membership.isCanReview(),
                                membership.getCreatedAt());
        }

        @Transactional(readOnly = true)
        public List<ProjectMemberResponse> getProjectMembers(
                        UUID organizationId,
                        UUID projectId,
                        UUID authenticatedUserId) {

                if (!organizationRepository.existsById(organizationId)) {
                        throw new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Organization not found.");
                }

                Project project = projectRepository.findById(projectId)
                                .filter(p -> p.getOrganizationId().equals(organizationId))
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Project not found."));

                boolean isOrganizationMember = organizationMembershipRepository
                                .existsByOrganizationIdAndUserId(
                                                organizationId, authenticatedUserId);

                if (!isOrganizationMember) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "You are not a member of this organization.");
                }

                boolean isProjectMember = projectMembershipRepository
                                .existsByProjectIdAndUserId(
                                                projectId, authenticatedUserId);

                if (!isProjectMember) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "You are not a member of this project.");
                }

                List<ProjectMembership> memberships = projectMembershipRepository.findAllByProjectId(projectId);

                List<UUID> userIds = memberships.stream()
                                .map(ProjectMembership::getUserId)
                                .toList();

                Map<UUID, User> usersById = userRepository.findAllById(userIds)
                                .stream()
                                .collect(Collectors.toMap(User::getId, user -> user));

                return memberships.stream()
                                .map(membership -> {
                                        User user = usersById.get(membership.getUserId());

                                        if (user == null) {
                                                throw new ResponseStatusException(
                                                                HttpStatus.INTERNAL_SERVER_ERROR,
                                                                "Project member account could not be loaded.");
                                        }

                                        return new ProjectMemberResponse(
                                                        projectId,
                                                        user.getId(),
                                                        user.getEmail(),
                                                        membership.getRole(),
                                                        membership.isCanReview(),
                                                        membership.getCreatedAt());
                                })
                                .toList();
        }

        @Transactional
        public ProjectMemberResponse updateProjectMember(
                        UUID organizationId,
                        UUID projectId,
                        UUID targetUserId,
                        UpdateProjectMemberRequest request,
                        UUID authenticatedUserId) {

                // 1. Verify organization exists.
                if (!organizationRepository.existsById(organizationId)) {
                        throw new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Organization not found.");
                }

                // 2. Lock the project row to serialize membership role changes.
                Project project = projectRepository.findByIdForUpdate(projectId)
                                .filter(p -> p.getOrganizationId().equals(organizationId))
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Project not found."));

                if (project.getStatus() != ProjectStatus.ACTIVE) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Cannot update members of an archived project.");
                }

                // 3. Verify caller belongs to the organization.
                OrganizationMembership organizationMembership = organizationMembershipRepository
                                .findByOrganizationIdAndUserId(
                                                organizationId, authenticatedUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.FORBIDDEN,
                                                "You are not a member of this organization."));

                OrganizationRole organizationRole = organizationMembership.getRole();

                boolean isOrganizationAdmin = organizationRole == OrganizationRole.ORG_OWNER
                                || organizationRole == OrganizationRole.ORG_ADMIN;

                // 4. Caller must also belong to this project.
                ProjectMembership callerMembership = projectMembershipRepository.findByProjectIdAndUserId(
                                projectId, authenticatedUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.FORBIDDEN,
                                                "You are not a member of this project."));

                boolean isProjectMaintainer = callerMembership.getRole() == ProjectRole.PROJECT_MAINTAINER;

                if (!isOrganizationAdmin && !isProjectMaintainer) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "You do not have permission to update project members.");
                }

                // 6. Validate the requested final role and permission together.
                if (request.role() == ProjectRole.PROJECT_VIEWER
                                && request.canReview()) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Project viewers cannot have review permission.");
                }

                // 7. Find the target membership.
                ProjectMembership targetMembership = projectMembershipRepository.findByProjectIdAndUserId(
                                projectId, targetUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Project member not found."));

                // Only organization owners/admins can grant or revoke review permission.
                // Other authorized maintainers must preserve the target member's permission.
                if (!isOrganizationAdmin
                                && request.canReview() != targetMembership.isCanReview()) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Only organization owners and admins can change review permission.");
                }

                // 8. Ensure the target account is active.
                User targetUser = userRepository.findById(targetUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "User not found."));

                if (targetUser.getStatus() != UserStatus.ACTIVE) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Cannot update a disabled user's project membership.");
                }

                // 9. Protect the last project maintainer.
                boolean removingMaintainer = targetMembership.getRole() == ProjectRole.PROJECT_MAINTAINER
                                && request.role() != ProjectRole.PROJECT_MAINTAINER;

                if (removingMaintainer
                                && projectMembershipRepository.countByProjectIdAndRole(
                                                projectId, ProjectRole.PROJECT_MAINTAINER) <= 1) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "A project must have at least one maintainer.");
                }

                // 10. Apply the requested final state without violating entity invariants.
                // Revoke reviewer permission before changing a reviewer to viewer.
                if (targetMembership.isCanReview() && !request.canReview()) {
                    targetMembership.changeReviewPermission(false);
                }

                targetMembership.changeRole(request.role());

                // Grant reviewer permission only after the role is no longer viewer.
                if (request.canReview() && !targetMembership.isCanReview()) {
                    targetMembership.changeReviewPermission(true);
                }

                projectMembershipRepository.flush();

                return new ProjectMemberResponse(
                                projectId,
                                targetUser.getId(),
                                targetUser.getEmail(),
                                targetMembership.getRole(),
                                targetMembership.isCanReview(),
                                targetMembership.getCreatedAt());
        }

        @Transactional
        public void removeProjectMember(
                        UUID organizationId,
                        UUID projectId,
                        UUID targetUserId,
                        UUID authenticatedUserId) {

                // 1. Verify organization exists.
                if (!organizationRepository.existsById(organizationId)) {
                        throw new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Organization not found.");
                }

                // 2. Lock the project row to serialize membership changes.
                Project project = projectRepository.findByIdForUpdate(projectId)
                                .filter(p -> p.getOrganizationId().equals(organizationId))
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Project not found."));

                if (project.getStatus() != ProjectStatus.ACTIVE) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Cannot remove members from an archived project.");
                }

                // 3. Verify caller belongs to the organization.
                OrganizationMembership organizationMembership = organizationMembershipRepository
                                .findByOrganizationIdAndUserId(
                                                organizationId,
                                                authenticatedUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.FORBIDDEN,
                                                "You are not a member of this organization."));

                OrganizationRole organizationRole = organizationMembership.getRole();

                boolean isOrganizationAdmin = organizationRole == OrganizationRole.ORG_OWNER
                                || organizationRole == OrganizationRole.ORG_ADMIN;

                // 4. Caller must also belong to this project.
                ProjectMembership callerMembership = projectMembershipRepository
                                .findByProjectIdAndUserId(projectId, authenticatedUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.FORBIDDEN,
                                                "You are not a member of this project."));

                boolean isProjectMaintainer = callerMembership.getRole() == ProjectRole.PROJECT_MAINTAINER;

                if (!isOrganizationAdmin && !isProjectMaintainer) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "You do not have permission to remove project members.");
                }

                // 5. Find the target membership.
                ProjectMembership targetMembership = projectMembershipRepository
                                .findByProjectIdAndUserId(projectId, targetUserId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Project member not found."));

                // 6. Project maintainers cannot remove other maintainers.
                if (!isOrganizationAdmin
                                && targetMembership.getRole() == ProjectRole.PROJECT_MAINTAINER) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Project maintainers cannot remove other maintainers.");
                }

                // 7. Protect the last project maintainer.
                if (targetMembership.getRole() == ProjectRole.PROJECT_MAINTAINER
                                && projectMembershipRepository.countByProjectIdAndRole(
                                                projectId,
                                                ProjectRole.PROJECT_MAINTAINER) <= 1) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "A project must have at least one maintainer.");
                }

                // 8. Remove the membership.
                projectMembershipRepository.delete(targetMembership);
                projectMembershipRepository.flush();
        }
}
