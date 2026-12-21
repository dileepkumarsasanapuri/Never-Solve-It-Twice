package com.neversolvetwice.project.controller;

import com.neversolvetwice.project.dto.AddProjectMemberRequest;
import com.neversolvetwice.project.dto.CreateProjectRequest;
import com.neversolvetwice.project.dto.ProjectMemberResponse;
import com.neversolvetwice.project.dto.ProjectResponse;
import com.neversolvetwice.project.dto.ProjectSummaryResponse;
import com.neversolvetwice.project.dto.UpdateProjectMemberRequest;
import com.neversolvetwice.project.service.ProjectQueryService;
import com.neversolvetwice.project.service.ProjectService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/projects")
public class ProjectController {

        private final ProjectService projectService;
        private final ProjectQueryService projectQueryService;

        public ProjectController(
                        ProjectService projectService,
                        ProjectQueryService projectQueryService) {
                this.projectService = projectService;
                this.projectQueryService = projectQueryService;
        }

        @PostMapping
        public ResponseEntity<ProjectResponse> createProject(
                        @PathVariable UUID organizationId,
                        @Valid @RequestBody CreateProjectRequest request,
                        @AuthenticationPrincipal Jwt jwt) {

                UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

                ProjectResponse response = projectService.createProject(
                                organizationId,
                                request,
                                authenticatedUserId);

                return ResponseEntity
                                .status(HttpStatus.CREATED)
                                .body(response);
        }

        @GetMapping
        public ResponseEntity<List<ProjectSummaryResponse>> getProjects(
                        @PathVariable UUID organizationId,
                        @AuthenticationPrincipal Jwt jwt) {

                UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

                List<ProjectSummaryResponse> projects = projectQueryService.getProjectsForUser(
                                organizationId,
                                authenticatedUserId);

                return ResponseEntity.ok(projects);
        }

        @PostMapping("/{projectId}/members")
        public ResponseEntity<ProjectMemberResponse> addProjectMember(
                        @PathVariable UUID organizationId,
                        @PathVariable UUID projectId,
                        @Valid @RequestBody AddProjectMemberRequest request,
                        @AuthenticationPrincipal Jwt jwt) {

                UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

                ProjectMemberResponse response = projectService.addProjectMember(
                                organizationId,
                                projectId,
                                request,
                                authenticatedUserId);

                return ResponseEntity
                                .status(HttpStatus.CREATED)
                                .body(response);
        }

        @GetMapping("/{projectId}/members")
        public ResponseEntity<List<ProjectMemberResponse>> getProjectMembers(
                        @PathVariable UUID organizationId,
                        @PathVariable UUID projectId,
                        @AuthenticationPrincipal Jwt jwt) {

                UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

                List<ProjectMemberResponse> response = projectService.getProjectMembers(
                                organizationId,
                                projectId,
                                authenticatedUserId);

                return ResponseEntity.ok(response);
        }

        @PatchMapping("/{projectId}/members/{userId}")
        public ResponseEntity<ProjectMemberResponse> updateProjectMember(
                        @PathVariable UUID organizationId,
                        @PathVariable UUID projectId,
                        @PathVariable UUID userId,
                        @Valid @RequestBody UpdateProjectMemberRequest request,
                        @AuthenticationPrincipal Jwt jwt) {

                UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

                ProjectMemberResponse response = projectService.updateProjectMember(
                                organizationId,
                                projectId,
                                userId,
                                request,
                                authenticatedUserId);

                return ResponseEntity.ok(response);
        }

        @DeleteMapping("/{projectId}/members/{userId}")
        public ResponseEntity<Void> removeProjectMember(
                        @PathVariable UUID organizationId,
                        @PathVariable UUID projectId,
                        @PathVariable UUID userId,
                        @AuthenticationPrincipal Jwt jwt) {

                UUID authenticatedUserId = UUID.fromString(jwt.getSubject());

                projectService.removeProjectMember(
                                organizationId,
                                projectId,
                                userId,
                                authenticatedUserId);

                return ResponseEntity.noContent().build();
        }
}