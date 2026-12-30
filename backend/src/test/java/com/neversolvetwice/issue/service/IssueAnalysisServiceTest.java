
package com.neversolvetwice.issue.service;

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
import com.neversolvetwice.project.repository.ProjectMembershipRepository;
import com.neversolvetwice.project.repository.ProjectRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IssueAnalysisServiceTest {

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
        private IssueAnalysisRepository issueAnalysisRepository;

        @InjectMocks
        private IssueAnalysisService issueAnalysisService;

        private UUID organizationId;
        private UUID projectId;
        private UUID issueId;
        private UUID userId;

        private Project project;
        private Issue issue;

        @BeforeEach
        void setUp() {

                organizationId = UUID.randomUUID();
                projectId = UUID.randomUUID();
                issueId = UUID.randomUUID();
                userId = UUID.randomUUID();

                project = new Project(
                                organizationId,
                                "Test Project",
                                "test-project",
                                "Test project description",
                                userId);

                issue = new Issue(
                                organizationId,
                                projectId,
                                userId,
                                "Incorrect premium calculation",
                                "Premium is calculated incorrectly.",
                                "billing",
                                "PREMIUM_CALCULATION_ERROR",
                                "Production",
                                "1.0.0");

                when(organizationRepository.existsById(organizationId))
                                .thenReturn(true);
        }

        private void stubContributorMembership() {
                ProjectMembership contributorMembership = mock(ProjectMembership.class);
                when(contributorMembership.getRole())
                                .thenReturn(ProjectRole.PROJECT_CONTRIBUTOR);
                when(projectMembershipRepository
                                .findByProjectIdAndUserId(projectId, userId))
                                .thenReturn(Optional.of(contributorMembership));
        }

        @Test
        void shouldCreateFirstAnalysisWithAttemptNumberOne() {

                when(projectRepository.findByIdForUpdate(projectId))
                                .thenReturn(Optional.of(project));

                when(organizationMembershipRepository
                                .existsByOrganizationIdAndUserId(organizationId, userId))
                                .thenReturn(true);

                stubContributorMembership();

                when(issueRepository.findByIdAndProjectIdAndOrganizationId(
                                issueId, projectId, organizationId))
                                .thenReturn(Optional.of(issue));

                when(issueAnalysisRepository
                                .existsByOrganizationIdAndProjectIdAndIssueIdAndStatusIn(
                                                organizationId,
                                                projectId,
                                                issueId,
                                                List.of(
                                                                IssueAnalysisStatus.QUEUED,
                                                                IssueAnalysisStatus.PROCESSING)))
                                .thenReturn(false);

                when(issueAnalysisRepository
                                .findTopByOrganizationIdAndProjectIdAndIssueIdOrderByAttemptNumberDesc(
                                                organizationId,
                                                projectId,
                                                issueId))
                                .thenReturn(Optional.empty());

                when(issueAnalysisRepository.saveAndFlush(any(IssueAnalysis.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));

                var response = issueAnalysisService.requestAnalysis(
                                organizationId,
                                projectId,
                                issueId,
                                userId);

                assertThat(response.status())
                                .isEqualTo(IssueAnalysisStatus.QUEUED);

                assertThat(response.attemptNumber()).isEqualTo(1);
                assertThat(response.requestedBy()).isEqualTo(userId);

                verify(issueAnalysisRepository).saveAndFlush(any(IssueAnalysis.class));
        }

        @Test
        void shouldRejectRequestWhenActiveAnalysisExists() {

                when(projectRepository.findByIdForUpdate(projectId))
                                .thenReturn(Optional.of(project));

                when(organizationMembershipRepository
                                .existsByOrganizationIdAndUserId(organizationId, userId))
                                .thenReturn(true);

                stubContributorMembership();

                when(issueRepository.findByIdAndProjectIdAndOrganizationId(
                                issueId, projectId, organizationId))
                                .thenReturn(Optional.of(issue));

                when(issueAnalysisRepository
                                .existsByOrganizationIdAndProjectIdAndIssueIdAndStatusIn(
                                                organizationId,
                                                projectId,
                                                issueId,
                                                List.of(
                                                                IssueAnalysisStatus.QUEUED,
                                                                IssueAnalysisStatus.PROCESSING)))
                                .thenReturn(true);

                assertThatThrownBy(() -> issueAnalysisService.requestAnalysis(
                                organizationId,
                                projectId,
                                issueId,
                                userId))
                                .isInstanceOf(ResponseStatusException.class)
                                .satisfies(exception -> {
                                        ResponseStatusException responseException = (ResponseStatusException) exception;

                                        assertThat(responseException.getStatusCode().value())
                                                        .isEqualTo(HttpStatus.CONFLICT.value());
                                });

                verify(issueAnalysisRepository, never())
                                .saveAndFlush(any(IssueAnalysis.class));
        }

        @Test
        void shouldIncrementAttemptNumberForRetry() {

                IssueAnalysis previousAnalysis = new IssueAnalysis(
                                organizationId,
                                projectId,
                                issueId,
                                userId,
                                1);
                UUID previousClaimToken = UUID.randomUUID();

                previousAnalysis.start(
                                "test-provider",
                                "test-model",
                                previousClaimToken,
                                Instant.now().plus(Duration.ofMinutes(2)));

                previousAnalysis.complete(
                                previousClaimToken,
                                "{\"summary\":\"Previous result\"}");

                when(projectRepository.findByIdForUpdate(projectId))
                                .thenReturn(Optional.of(project));

                when(organizationMembershipRepository
                                .existsByOrganizationIdAndUserId(organizationId, userId))
                                .thenReturn(true);

                stubContributorMembership();

                when(issueRepository.findByIdAndProjectIdAndOrganizationId(
                                issueId, projectId, organizationId))
                                .thenReturn(Optional.of(issue));

                when(issueAnalysisRepository
                                .existsByOrganizationIdAndProjectIdAndIssueIdAndStatusIn(
                                                organizationId,
                                                projectId,
                                                issueId,
                                                List.of(
                                                                IssueAnalysisStatus.QUEUED,
                                                                IssueAnalysisStatus.PROCESSING)))
                                .thenReturn(false);

                when(issueAnalysisRepository
                                .findTopByOrganizationIdAndProjectIdAndIssueIdOrderByAttemptNumberDesc(
                                                organizationId,
                                                projectId,
                                                issueId))
                                .thenReturn(Optional.of(previousAnalysis));

                when(issueAnalysisRepository.saveAndFlush(any(IssueAnalysis.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));

                var response = issueAnalysisService.requestAnalysis(
                                organizationId,
                                projectId,
                                issueId,
                                userId);

                assertThat(response.attemptNumber()).isEqualTo(2);
                assertThat(response.status())
                                .isEqualTo(IssueAnalysisStatus.QUEUED);
        }

        @Test
        void shouldReturnAnalysisHistoryNewestFirst() {

                IssueAnalysis first = new IssueAnalysis(
                                organizationId,
                                projectId,
                                issueId,
                                userId,
                                1);

                IssueAnalysis second = new IssueAnalysis(
                                organizationId,
                                projectId,
                                issueId,
                                userId,
                                2);

                when(projectRepository.findById(projectId))
                                .thenReturn(Optional.of(project));

                when(organizationMembershipRepository
                                .existsByOrganizationIdAndUserId(organizationId, userId))
                                .thenReturn(true);

                when(projectMembershipRepository
                                .existsByProjectIdAndUserId(projectId, userId))
                                .thenReturn(true);

                when(issueRepository.findByIdAndProjectIdAndOrganizationId(
                                issueId, projectId, organizationId))
                                .thenReturn(Optional.of(issue));

                when(issueAnalysisRepository
                                .findAllByOrganizationIdAndProjectIdAndIssueIdOrderByAttemptNumberDesc(
                                                organizationId,
                                                projectId,
                                                issueId))
                                .thenReturn(List.of(second, first));

                var history = issueAnalysisService.getAnalysisHistory(
                                organizationId,
                                projectId,
                                issueId,
                                userId);

                assertThat(history).hasSize(2);
                assertThat(history)
                                .extracting(response -> response.attemptNumber())
                                .containsExactly(2, 1);
        }

        @Test
        void shouldRejectAnalysisRequestFromNonOrganizationMember() {

                when(projectRepository.findByIdForUpdate(projectId))
                                .thenReturn(Optional.of(project));

                when(organizationMembershipRepository
                                .existsByOrganizationIdAndUserId(organizationId, userId))
                                .thenReturn(false);

                assertThatThrownBy(() -> issueAnalysisService.requestAnalysis(
                                organizationId,
                                projectId,
                                issueId,
                                userId))
                                .isInstanceOf(ResponseStatusException.class)
                                .satisfies(exception -> {
                                        ResponseStatusException responseException = (ResponseStatusException) exception;

                                        assertThat(responseException.getStatusCode().value())
                                                        .isEqualTo(HttpStatus.FORBIDDEN.value());
                                });

                verify(issueAnalysisRepository, never())
                                .saveAndFlush(any(IssueAnalysis.class));
        }

        @Test
        void shouldForbidProjectViewerFromRequestingAnalysis() {

                com.neversolvetwice.project.entity.ProjectMembership viewerMembership =
                                mock(com.neversolvetwice.project.entity.ProjectMembership.class);

                when(projectRepository.findByIdForUpdate(projectId))
                                .thenReturn(Optional.of(project));

                when(organizationMembershipRepository
                                .existsByOrganizationIdAndUserId(organizationId, userId))
                                .thenReturn(true);

                when(projectMembershipRepository
                                .findByProjectIdAndUserId(projectId, userId))
                                .thenReturn(Optional.of(viewerMembership));

                when(viewerMembership.getRole())
                                .thenReturn(com.neversolvetwice.project.entity.ProjectRole.PROJECT_VIEWER);

                assertThatThrownBy(() -> issueAnalysisService.requestAnalysis(
                                organizationId,
                                projectId,
                                issueId,
                                userId))
                                .isInstanceOf(ResponseStatusException.class)
                                .satisfies(exception -> {
                                        ResponseStatusException responseException = (ResponseStatusException) exception;

                                        assertThat(responseException.getStatusCode().value())
                                                        .isEqualTo(HttpStatus.FORBIDDEN.value());
                                });

                verify(issueAnalysisRepository, never())
                                .saveAndFlush(any(IssueAnalysis.class));
        }

        @Test
        void shouldRejectAnalysisRequestForArchivedProject() {

                when(projectRepository.findByIdForUpdate(projectId))
                                .thenReturn(Optional.of(project));

                when(organizationMembershipRepository
                                .existsByOrganizationIdAndUserId(organizationId, userId))
                                .thenReturn(true);

                stubContributorMembership();

                project.archive();

                assertThatThrownBy(() -> issueAnalysisService.requestAnalysis(
                                organizationId,
                                projectId,
                                issueId,
                                userId))
                                .isInstanceOf(ResponseStatusException.class)
                                .satisfies(exception -> {
                                        ResponseStatusException responseException = (ResponseStatusException) exception;

                                        assertThat(responseException.getStatusCode().value())
                                                        .isEqualTo(HttpStatus.CONFLICT.value());
                                });

                verify(issueAnalysisRepository, never())
                                .saveAndFlush(any(IssueAnalysis.class));
        }
}
