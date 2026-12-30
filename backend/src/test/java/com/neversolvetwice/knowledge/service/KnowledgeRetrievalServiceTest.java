
package com.neversolvetwice.knowledge.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.neversolvetwice.issue.ai.config.EmbeddingProperties;
import com.neversolvetwice.issue.entity.Issue;
import com.neversolvetwice.issue.entity.Resolution;
import com.neversolvetwice.issue.entity.ResolutionStatus;
import com.neversolvetwice.issue.entity.VerificationOutcome;
import com.neversolvetwice.issue.entity.VerificationRecord;
import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;
import com.neversolvetwice.knowledge.dto.LearningDetailResponse;
import com.neversolvetwice.knowledge.entity.LearningIndexingStatus;
import com.neversolvetwice.knowledge.entity.LearningLifecycleStatus;
import com.neversolvetwice.knowledge.entity.LearningProposal;
import com.neversolvetwice.knowledge.entity.LearningReview;
import com.neversolvetwice.knowledge.entity.LearningReviewAction;
import com.neversolvetwice.knowledge.port.EmbeddingPort;
import com.neversolvetwice.knowledge.repository.KnowledgeRetrievalRepository;
import com.neversolvetwice.organization.repository.OrganizationMembershipRepository;
import com.neversolvetwice.organization.repository.OrganizationRepository;
import com.neversolvetwice.project.entity.Project;
import com.neversolvetwice.project.repository.ProjectMembershipRepository;
import com.neversolvetwice.project.repository.ProjectRepository;
import com.neversolvetwice.issue.repository.IssueRepository;
import com.neversolvetwice.issue.repository.ResolutionRepository;
import com.neversolvetwice.issue.repository.VerificationRecordRepository;
import com.neversolvetwice.knowledge.repository.LearningProposalRepository;
import com.neversolvetwice.knowledge.repository.LearningReviewRepository;
import com.neversolvetwice.issue.entity.Issue;
import com.neversolvetwice.issue.entity.Resolution;
import com.neversolvetwice.knowledge.dto.LearningDetailResponse;
import com.neversolvetwice.knowledge.entity.LearningProposal;
import com.neversolvetwice.knowledge.entity.LearningIndexingStatus;
import com.neversolvetwice.knowledge.entity.LearningLifecycleStatus;
import com.neversolvetwice.issue.entity.VerificationOutcome;
import com.neversolvetwice.issue.entity.VerificationRecord;
import com.neversolvetwice.knowledge.entity.LearningReview;
import com.neversolvetwice.knowledge.entity.LearningReviewAction;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import com.neversolvetwice.knowledge.model.EmbeddingResult;

@ExtendWith(MockitoExtension.class)
class KnowledgeRetrievalServiceTest {

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private OrganizationMembershipRepository organizationMembershipRepository;

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private ProjectMembershipRepository projectMembershipRepository;

    @Mock
    private KnowledgeRetrievalRepository knowledgeRetrievalRepository;

    @Mock
    private ObjectProvider<EmbeddingPort> embeddingPortProvider;

    @Mock
    private Project project;

    @Mock
    private LearningProposalRepository learningProposalRepository;

    @Mock
    private LearningReviewRepository learningReviewRepository;

    @Mock
    private ResolutionRepository resolutionRepository;

    @Mock
    private IssueRepository issueRepository;

    @Mock
    private VerificationRecordRepository verificationRecordRepository;

    private EmbeddingProperties embeddingProperties;
    private KnowledgeRetrievalService service;

    private UUID organizationId;
    private UUID projectId;
    private UUID userId;

    @BeforeEach
    void setUp() {
        organizationId = UUID.randomUUID();
        projectId = UUID.randomUUID();
        userId = UUID.randomUUID();

        embeddingProperties = new EmbeddingProperties();

        service = new KnowledgeRetrievalService(
                organizationRepository,
                organizationMembershipRepository,
                projectRepository,
                projectMembershipRepository,
                knowledgeRetrievalRepository,
                learningProposalRepository,
                learningReviewRepository,
                resolutionRepository,
                issueRepository,
                verificationRecordRepository,
                embeddingProperties,
                embeddingPortProvider);

        when(organizationRepository.existsById(organizationId))
                .thenReturn(true);

        when(projectRepository.findById(projectId))
                .thenReturn(Optional.of(project));

        when(project.getOrganizationId())
                .thenReturn(organizationId);

        when(organizationMembershipRepository
                .existsByOrganizationIdAndUserId(organizationId, userId))
                .thenReturn(true);
    }

    @Test
    void shouldRejectOrganizationMemberWithoutProjectMembership() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(false);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.browse(
                        organizationId,
                        projectId,
                        userId,
                        null,
                        null,
                        0,
                        10));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        verifyNoInteractions(knowledgeRetrievalRepository);
    }

    @Test
    void shouldAllowProjectMemberToBrowseWhenEmbeddingsAreDisabled() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        Page<KnowledgeSearchResult> expected = Page.empty(PageRequest.of(0, 10));

        when(knowledgeRetrievalRepository.browse(
                organizationId,
                projectId,
                null,
                null,
                PageRequest.of(0, 10)))
                .thenReturn(expected);

        Page<KnowledgeSearchResult> actual = service.browse(
                organizationId,
                projectId,
                userId,
                null,
                null,
                0,
                10);

        assertEquals(expected, actual);

        verify(knowledgeRetrievalRepository).browse(
                organizationId,
                projectId,
                null,
                null,
                PageRequest.of(0, 10));
    }

    @Test
    void shouldFallbackToLexicalSearchWhenEmbeddingsAreDisabled() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        Page<KnowledgeSearchResult> expected = Page.empty(PageRequest.of(0, 10));

        when(knowledgeRetrievalRepository.lexicalSearch(
                organizationId,
                projectId,
                null,
                null,
                "premium calculation",
                PageRequest.of(0, 10)))
                .thenReturn(expected);

        Page<KnowledgeSearchResult> actual = service.search(
                organizationId,
                projectId,
                userId,
                "premium calculation",
                null,
                null,
                0,
                10);

        assertEquals(expected, actual);

        verifyNoInteractions(embeddingPortProvider);
        verify(knowledgeRetrievalRepository).lexicalSearch(
                organizationId,
                projectId,
                null,
                null,
                "premium calculation",
                PageRequest.of(0, 10));
    }

    @Test
    void shouldFallbackToLexicalSearchWhenEmbeddingFailsInUserSearch() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        configureEmbeddingProperties();

        EmbeddingPort embeddingPort = org.mockito.Mockito.mock(EmbeddingPort.class);

        when(embeddingPortProvider.getIfAvailable()).thenReturn(embeddingPort);
        when(embeddingPort.embedQuery("premium calculation"))
                .thenThrow(new RuntimeException("Embedding outage"));

        Page<KnowledgeSearchResult> expected = Page.empty(PageRequest.of(0, 10));

        when(knowledgeRetrievalRepository.lexicalSearch(
                organizationId,
                projectId,
                null,
                null,
                "premium calculation",
                PageRequest.of(0, 10)))
                .thenReturn(expected);

        Page<KnowledgeSearchResult> actual = service.search(
                organizationId,
                projectId,
                userId,
                "premium calculation",
                null,
                null,
                0,
                10);

        assertEquals(expected, actual);
    }

    @Test
    void shouldGenerateQueryEmbeddingAndExecuteSemanticSearch() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        embeddingProperties.setEnabled(true);
        embeddingProperties.setProvider("test");
        embeddingProperties.setBaseUrl("https://api.example.com/v1");
        embeddingProperties.setApiKey("test-key");
        embeddingProperties.setModel("test-embedding-v1");
        embeddingProperties.setDimensions(3);

        EmbeddingPort embeddingPort = org.mockito.Mockito.mock(EmbeddingPort.class);

        when(embeddingPortProvider.getIfAvailable())
                .thenReturn(embeddingPort);

        when(embeddingPort.embedQuery("premium calculation"))
                .thenReturn(new EmbeddingResult(List.of(1.0, 0.0, 0.0)));

        when(embeddingPort.providerName()).thenReturn("test");
        when(embeddingPort.modelName()).thenReturn("test-embedding-v1");

        Page<KnowledgeSearchResult> expected = Page.empty(PageRequest.of(0, 10));

        when(knowledgeRetrievalRepository.search(
                eq(organizationId),
                eq(projectId),
                eq(null),
                eq(null),
                eq("test:test-embedding-v1"),
                eq(3),
                eq("premium calculation"),
                any(float[].class),
                eq(PageRequest.of(0, 10))))
                .thenReturn(expected);

        Page<KnowledgeSearchResult> actual = service.search(
                organizationId,
                projectId,
                userId,
                " premium calculation ",
                null,
                null,
                0,
                10);

        assertEquals(expected, actual);

        verify(embeddingPort).embedQuery("premium calculation");

        org.mockito.ArgumentCaptor<float[]> vectorCaptor = org.mockito.ArgumentCaptor.forClass(float[].class);

        verify(knowledgeRetrievalRepository).search(
                eq(organizationId),
                eq(projectId),
                eq(null),
                eq(null),
                eq("test:test-embedding-v1"),
                eq(3),
                eq("premium calculation"),
                vectorCaptor.capture(),
                eq(PageRequest.of(0, 10)));

        org.junit.jupiter.api.Assertions.assertArrayEquals(
                new float[] { 1.0f, 0.0f, 0.0f },
                vectorCaptor.getValue());
    }

    @Test
    void shouldRejectNegativePageNumber() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.browse(
                        organizationId,
                        projectId,
                        userId,
                        null,
                        null,
                        -1,
                        10));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verifyNoInteractions(knowledgeRetrievalRepository);
    }

    @Test
    void shouldRejectInvalidPaginationInSemanticSearchBeforeCallingEmbeddingProvider() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.search(
                        organizationId,
                        projectId,
                        userId,
                        "premium calculation",
                        null,
                        null,
                        -1,
                        10));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verifyNoInteractions(embeddingPortProvider);
        verifyNoInteractions(knowledgeRetrievalRepository);
    }

    @Test
    void shouldRejectPageSizeAboveMaximum() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.browse(
                        organizationId,
                        projectId,
                        userId,
                        null,
                        null,
                        0,
                        51));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verifyNoInteractions(knowledgeRetrievalRepository);
    }

    @Test
    void shouldRejectBlankSemanticSearchQuery() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.search(
                        organizationId,
                        projectId,
                        userId,
                        "   ",
                        null,
                        null,
                        0,
                        10));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verifyNoInteractions(embeddingPortProvider);
        verifyNoInteractions(knowledgeRetrievalRepository);
    }

    @Test
    void shouldFindLearningByIdForAuthorizedProjectMember() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        UUID learningId = UUID.randomUUID();
        UUID resolutionId = UUID.randomUUID();
        UUID issueId = UUID.randomUUID();
        UUID proposerId = UUID.randomUUID();
        UUID reviewerId = UUID.randomUUID();

        java.time.Instant indexedAt = java.time.Instant.now();
        java.time.Instant approvedAt = java.time.Instant.now();

        KnowledgeSearchResult learning = new KnowledgeSearchResult(
                learningId,
                1,
                "Incorrect premium calculation",
                "Premium was calculated incorrectly",
                "Policy",
                "Incorrect calculation logic",
                "Updated calculation logic",
                "Active policy",
                List.of("v1"),
                "Verified",
                "No known limitations",
                "Revert the calculation change",
                List.of("premium"),
                indexedAt);

        LearningProposal proposal = org.mockito.Mockito.mock(LearningProposal.class);
        Resolution resolution = org.mockito.Mockito.mock(Resolution.class);
        Issue issue = org.mockito.Mockito.mock(Issue.class);

        when(knowledgeRetrievalRepository.findById(
                organizationId, projectId, learningId))
                .thenReturn(Optional.of(learning));

        when(learningProposalRepository.findByIdAndOrganizationIdAndProjectId(
                learningId, organizationId, projectId))
                .thenReturn(Optional.of(proposal));

        when(proposal.getSourceResolutionId()).thenReturn(resolutionId);
        when(proposal.getProposerId()).thenReturn(proposerId);
        when(proposal.getApprovedBy()).thenReturn(reviewerId);
        when(proposal.getApprovedAt()).thenReturn(approvedAt);
        when(proposal.getLifecycleStatus()).thenReturn(LearningLifecycleStatus.APPROVED);
        when(proposal.getIndexingStatus()).thenReturn(LearningIndexingStatus.INDEXED);
        when(proposal.getRevision()).thenReturn(1);

        when(resolutionRepository.findByIdAndProjectIdAndOrganizationId(
                resolutionId, projectId, organizationId))
                .thenReturn(Optional.of(resolution));

        when(resolution.getId()).thenReturn(resolutionId);
        when(resolution.getIssueId()).thenReturn(issueId);
        when(resolution.getAuthorId()).thenReturn(proposerId);
        when(resolution.getChangeSummary()).thenReturn("Fixed premium calculation");

        when(issueRepository.findByIdAndProjectIdAndOrganizationId(
                issueId, projectId, organizationId))
                .thenReturn(Optional.of(issue));

        when(issue.getId()).thenReturn(issueId);
        when(issue.getTitle()).thenReturn("Incorrect premium calculation");
        when(issue.getComponent()).thenReturn("Policy");
        when(issue.getAffectedVersion()).thenReturn("v1");

        UUID verifierId = UUID.randomUUID();
        UUID historyReviewerId = UUID.randomUUID();

        java.time.Instant verifiedAt = java.time.Instant.now();
        java.time.Instant reviewedAt = java.time.Instant.now();

        VerificationRecord verification = org.mockito.Mockito.mock(VerificationRecord.class);

        when(verification.getVerifierId()).thenReturn(verifierId);
        when(verification.getMethod()).thenReturn("AUTOMATED_TEST");
        when(verification.getOutcome()).thenReturn(VerificationOutcome.SUCCESS);
        when(verification.getVerifiedAt()).thenReturn(verifiedAt);

        LearningReview review = org.mockito.Mockito.mock(LearningReview.class);

        when(review.getReviewerId()).thenReturn(historyReviewerId);
        when(review.getAction()).thenReturn(LearningReviewAction.APPROVED);
        when(review.getComments()).thenReturn("Verified against the acceptance criteria");
        when(review.getProposalRevision()).thenReturn(1);
        when(review.getCreatedAt()).thenReturn(reviewedAt);

        when(verificationRecordRepository
                .findAllByResolutionIdAndProjectIdAndOrganizationIdOrderByVerifiedAtDesc(
                        resolutionId, projectId, organizationId))
                .thenReturn(List.of(verification));

        when(learningReviewRepository
                .findAllByLearningIdAndProjectIdAndOrganizationIdOrderByCreatedAtDesc(
                        learningId, projectId, organizationId))
                .thenReturn(List.of(review));

        LearningDetailResponse actual = service.findById(
                organizationId, projectId, userId, learningId);

        assertEquals(learningId, actual.id());
        assertEquals("Incorrect premium calculation", actual.problem());
        assertEquals(LearningLifecycleStatus.APPROVED, actual.lifecycleStatus());
        assertEquals(LearningIndexingStatus.INDEXED, actual.indexingStatus());
        assertEquals(1, actual.revision());
        assertEquals(indexedAt, actual.indexedAt());

        assertEquals(proposerId, actual.provenance().proposerId());
        assertEquals(reviewerId, actual.provenance().approvedBy());
        assertEquals(approvedAt, actual.provenance().approvedAt());

        assertEquals(issueId, actual.provenance().sourceIssue().id());
        assertEquals("Incorrect premium calculation",
                actual.provenance().sourceIssue().title());

        assertEquals(resolutionId, actual.provenance().sourceResolution().id());
        assertEquals("Fixed premium calculation",
                actual.provenance().sourceResolution().changeSummary());

        assertEquals(1, actual.provenance().verifications().size());
        assertEquals(verifierId,
                actual.provenance().verifications().get(0).verifierId());
        assertEquals("AUTOMATED_TEST",
                actual.provenance().verifications().get(0).method());
        assertEquals(VerificationOutcome.SUCCESS,
                actual.provenance().verifications().get(0).outcome());
        assertEquals(verifiedAt,
                actual.provenance().verifications().get(0).verifiedAt());

        assertEquals(1, actual.provenance().reviews().size());
        assertEquals(historyReviewerId,
                actual.provenance().reviews().get(0).reviewerId());
        assertEquals(LearningReviewAction.APPROVED,
                actual.provenance().reviews().get(0).action());
        assertEquals("Verified against the acceptance criteria",
                actual.provenance().reviews().get(0).comments());
        assertEquals(1,
                actual.provenance().reviews().get(0).proposalRevision());
        assertEquals(reviewedAt,
                actual.provenance().reviews().get(0).createdAt());
        verify(knowledgeRetrievalRepository).findById(
                organizationId, projectId, learningId);
    }

    @Test
    void shouldReturnNotFoundWhenLearningDoesNotExist() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        UUID learningId = UUID.randomUUID();

        when(knowledgeRetrievalRepository.findById(
                organizationId, projectId, learningId))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.findById(
                        organizationId,
                        projectId,
                        userId,
                        learningId));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());

        verify(knowledgeRetrievalRepository).findById(
                organizationId, projectId, learningId);

        verifyNoInteractions(
                learningProposalRepository,
                resolutionRepository,
                issueRepository,
                verificationRecordRepository,
                learningReviewRepository);
    }

    @Test
    void shouldRejectLearningLookupForNonProjectMember() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(false);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.findById(
                        organizationId,
                        projectId,
                        userId,
                        UUID.randomUUID()));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        verifyNoInteractions(knowledgeRetrievalRepository);
    }

    @Test
    void shouldUseLexicalSearchForInvestigationWhenEmbeddingsAreDisabled() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        Page<KnowledgeSearchResult> expected =
                Page.empty(PageRequest.of(0, 5));

        when(knowledgeRetrievalRepository.lexicalSearch(
                organizationId,
                projectId,
                "Policy",
                "premium",
                "premium calculation",
                PageRequest.of(0, 5)))
                .thenReturn(expected);

        List<KnowledgeSearchResult> actual =
                service.searchForInvestigation(
                        organizationId,
                        projectId,
                        userId,
                        " premium calculation ",
                        " Policy ",
                        " premium ",
                        5);

        assertEquals(expected.getContent(), actual);

        verify(knowledgeRetrievalRepository).lexicalSearch(
                organizationId,
                projectId,
                "Policy",
                "premium",
                "premium calculation",
                PageRequest.of(0, 5));

        verifyNoInteractions(embeddingPortProvider);
    }

    @Test
    void shouldUseLexicalSearchWhenEmbeddingProviderIsUnavailable() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        configureEmbeddingProperties();

        when(embeddingPortProvider.getIfAvailable())
                .thenReturn(null);

        Page<KnowledgeSearchResult> expected =
                Page.empty(PageRequest.of(0, 8));

        when(knowledgeRetrievalRepository.lexicalSearch(
                organizationId,
                projectId,
                null,
                null,
                "incorrect premium",
                PageRequest.of(0, 8)))
                .thenReturn(expected);

        List<KnowledgeSearchResult> actual =
                service.searchForInvestigation(
                        organizationId,
                        projectId,
                        userId,
                        "incorrect premium",
                        null,
                        null,
                        8);

        assertEquals(expected.getContent(), actual);

        verify(embeddingPortProvider).getIfAvailable();

        verify(knowledgeRetrievalRepository).lexicalSearch(
                organizationId,
                projectId,
                null,
                null,
                "incorrect premium",
                PageRequest.of(0, 8));
    }

    @Test
    void shouldUseHybridSearchForInvestigationWhenEmbeddingProviderIsAvailable() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        configureEmbeddingProperties();

        EmbeddingPort embeddingPort =
                org.mockito.Mockito.mock(EmbeddingPort.class);

        when(embeddingPortProvider.getIfAvailable())
                .thenReturn(embeddingPort);

        when(embeddingPort.embedQuery("premium calculation"))
                .thenReturn(new EmbeddingResult(List.of(1.0, 0.0, 0.0)));

        when(embeddingPort.providerName()).thenReturn("test");
        when(embeddingPort.modelName()).thenReturn("test-embedding-v1");

        Page<KnowledgeSearchResult> expected =
                Page.empty(PageRequest.of(0, 4));

        when(knowledgeRetrievalRepository.search(
                eq(organizationId),
                eq(projectId),
                eq("Policy"),
                eq("premium"),
                eq("test:test-embedding-v1"),
                eq(3),
                eq("premium calculation"),
                any(float[].class),
                eq(PageRequest.of(0, 4))))
                .thenReturn(expected);

        List<KnowledgeSearchResult> actual =
                service.searchForInvestigation(
                        organizationId,
                        projectId,
                        userId,
                        " premium calculation ",
                        " Policy ",
                        " premium ",
                        4);

        assertEquals(expected.getContent(), actual);

        verify(embeddingPort).embedQuery("premium calculation");

        verify(knowledgeRetrievalRepository).search(
                eq(organizationId),
                eq(projectId),
                eq("Policy"),
                eq("premium"),
                eq("test:test-embedding-v1"),
                eq(3),
                eq("premium calculation"),
                any(float[].class),
                eq(PageRequest.of(0, 4)));

        verifyNoMoreInteractions(knowledgeRetrievalRepository);
    }

    @Test
    void shouldRejectInvestigationSearchForNonProjectMember() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(false);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.searchForInvestigation(
                        organizationId,
                        projectId,
                        userId,
                        "premium calculation",
                        null,
                        null,
                        5));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        verifyNoInteractions(
                knowledgeRetrievalRepository,
                embeddingPortProvider);
    }

    @Test
    void shouldRejectInvestigationSearchLimitAboveMaximum() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.searchForInvestigation(
                        organizationId,
                        projectId,
                        userId,
                        "premium calculation",
                        null,
                        null,
                        9));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verifyNoInteractions(
                knowledgeRetrievalRepository,
                embeddingPortProvider);
    }

    @Test
    void shouldFallbackToLexicalSearchWhenEmbeddingProviderThrows() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        configureEmbeddingProperties();

        EmbeddingPort embeddingPort =
                org.mockito.Mockito.mock(EmbeddingPort.class);

        when(embeddingPortProvider.getIfAvailable())
                .thenReturn(embeddingPort);

        when(embeddingPort.embedQuery("premium calculation"))
                .thenThrow(new RuntimeException("Embedding service timeout"));

        Page<KnowledgeSearchResult> expected =
                Page.empty(PageRequest.of(0, 4));

        when(knowledgeRetrievalRepository.lexicalSearch(
                organizationId,
                projectId,
                "Policy",
                "premium",
                "premium calculation",
                PageRequest.of(0, 4)))
                .thenReturn(expected);

        var actual = service.searchForInvestigationWithMode(
                organizationId,
                projectId,
                userId,
                "premium calculation",
                "Policy",
                "premium",
                4);

        assertEquals(
                com.neversolvetwice.knowledge.model.KnowledgeSearchMode.LEXICAL,
                actual.mode());
        assertEquals(expected.getContent(), actual.results());

        verify(knowledgeRetrievalRepository).lexicalSearch(
                organizationId,
                projectId,
                "Policy",
                "premium",
                "premium calculation",
                PageRequest.of(0, 4));
    }

    @Test
    void shouldFallbackToLexicalSearchWhenEmbeddingDimensionsMismatch() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        configureEmbeddingProperties();

        EmbeddingPort embeddingPort =
                org.mockito.Mockito.mock(EmbeddingPort.class);

        when(embeddingPortProvider.getIfAvailable())
                .thenReturn(embeddingPort);

        when(embeddingPort.embedQuery("premium calculation"))
                .thenReturn(new EmbeddingResult(List.of(1.0, 0.0)));

        Page<KnowledgeSearchResult> expected =
                Page.empty(PageRequest.of(0, 4));

        when(knowledgeRetrievalRepository.lexicalSearch(
                organizationId,
                projectId,
                null,
                null,
                "premium calculation",
                PageRequest.of(0, 4)))
                .thenReturn(expected);

        var actual = service.searchForInvestigationWithMode(
                organizationId,
                projectId,
                userId,
                "premium calculation",
                null,
                null,
                4);

        assertEquals(
                com.neversolvetwice.knowledge.model.KnowledgeSearchMode.LEXICAL,
                actual.mode());
        assertEquals(expected.getContent(), actual.results());

        verify(knowledgeRetrievalRepository).lexicalSearch(
                organizationId,
                projectId,
                null,
                null,
                "premium calculation",
                PageRequest.of(0, 4));
    }

    @Test
    void shouldFallbackToLexicalSearchWhenEmbeddingReturnsNullOrBlankMetadata() {
        when(projectMembershipRepository
                .existsByProjectIdAndUserId(projectId, userId))
                .thenReturn(true);

        configureEmbeddingProperties();

        EmbeddingPort embeddingPort =
                org.mockito.Mockito.mock(EmbeddingPort.class);

        when(embeddingPortProvider.getIfAvailable())
                .thenReturn(embeddingPort);

        when(embeddingPort.embedQuery("premium calculation"))
                .thenReturn(null);

        Page<KnowledgeSearchResult> expected =
                Page.empty(PageRequest.of(0, 4));

        when(knowledgeRetrievalRepository.lexicalSearchWithComponentBoost(
                organizationId,
                projectId,
                null,
                "Policy",
                null,
                "premium calculation",
                PageRequest.of(0, 4)))
                .thenReturn(expected);

        var actual = service.searchForInvestigationWithPreferredComponent(
                organizationId,
                projectId,
                userId,
                "premium calculation",
                null,
                "Policy",
                null,
                4);

        assertEquals(
                com.neversolvetwice.knowledge.model.KnowledgeSearchMode.LEXICAL,
                actual.mode());
        assertEquals(expected.getContent(), actual.results());

        when(embeddingPort.embedQuery("premium calculation"))
                .thenReturn(new EmbeddingResult(List.of(1.0, 0.0, 0.0)));
        when(embeddingPort.providerName()).thenReturn("   ");

        var blankProviderResult = service.searchForInvestigationWithPreferredComponent(
                organizationId,
                projectId,
                userId,
                "premium calculation",
                null,
                "Policy",
                null,
                4);

        assertEquals(
                com.neversolvetwice.knowledge.model.KnowledgeSearchMode.LEXICAL,
                blankProviderResult.mode());
    }

    private void configureEmbeddingProperties() {
        embeddingProperties.setEnabled(true);
        embeddingProperties.setProvider("test");
        embeddingProperties.setBaseUrl("https://api.example.com/v1");
        embeddingProperties.setApiKey("test-key");
        embeddingProperties.setModel("test-embedding-v1");
        embeddingProperties.setDimensions(3);
    }
}
