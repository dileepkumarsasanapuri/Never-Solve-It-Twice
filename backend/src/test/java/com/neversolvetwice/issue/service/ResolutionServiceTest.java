package com.neversolvetwice.issue.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.neversolvetwice.issue.dto.CreateResolutionRequest;
import com.neversolvetwice.issue.repository.IssueRepository;
import com.neversolvetwice.issue.repository.ResolutionRepository;
import com.neversolvetwice.issue.repository.VerificationRecordRepository;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;
import com.neversolvetwice.project.entity.Project;
import com.neversolvetwice.project.entity.ProjectMembership;
import com.neversolvetwice.project.entity.ProjectRole;
import com.neversolvetwice.project.repository.ProjectMembershipRepository;
import com.neversolvetwice.project.repository.ProjectRepository;

@ExtendWith(MockitoExtension.class)
class ResolutionServiceTest {

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private OrganizationMembershipRepository organizationMembershipRepository;

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private ProjectMembershipRepository projectMembershipRepository;

    @Mock
    private IssueRepository issueRepository;

    @Mock
    private ResolutionRepository resolutionRepository;

    @Mock
    private VerificationRecordRepository verificationRecordRepository;

    @InjectMocks
    private ResolutionService resolutionService;

    private UUID organizationId;
    private UUID projectId;
    private UUID issueId;
    private UUID resolutionId;
    private UUID userId;

    @BeforeEach
    void setUp() {
        organizationId = UUID.randomUUID();
        projectId = UUID.randomUUID();
        issueId = UUID.randomUUID();
        resolutionId = UUID.randomUUID();
        userId = UUID.randomUUID();

        Project project = new Project(
                organizationId,
                "Test Project",
                "test-project",
                "Project description",
                userId);

        ProjectMembership viewer = mock(ProjectMembership.class);
        when(viewer.getRole()).thenReturn(ProjectRole.PROJECT_VIEWER);

        when(organizationRepository.existsById(organizationId)).thenReturn(true);
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(organizationMembershipRepository.existsByOrganizationIdAndUserId(
                organizationId, userId)).thenReturn(true);
        when(projectMembershipRepository.findByProjectIdAndUserId(projectId, userId))
                .thenReturn(Optional.of(viewer));
    }

    @Test
    void shouldForbidProjectViewerFromCreatingResolution() {
        CreateResolutionRequest request = new CreateResolutionRequest(
                "Attempted fix",
                "Viewer should not be allowed to write.");

        assertThatThrownBy(() -> resolutionService.createResolution(
                organizationId,
                projectId,
                issueId,
                request,
                userId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> assertThat(
                        ((ResponseStatusException) exception).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(issueRepository, resolutionRepository);
    }

    @Test
    void shouldForbidProjectViewerFromSubmittingResolutionForVerification() {
        assertThatThrownBy(() -> resolutionService.submitForVerification(
                organizationId,
                projectId,
                issueId,
                resolutionId,
                userId))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> assertThat(
                        ((ResponseStatusException) exception).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(resolutionRepository, verificationRecordRepository);
    }
}
