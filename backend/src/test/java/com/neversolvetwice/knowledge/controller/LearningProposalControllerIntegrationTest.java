package com.neversolvetwice.knowledge.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestTemplate;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;
import com.neversolvetwice.knowledge.port.EmbeddingPort;
import com.neversolvetwice.knowledge.repository.KnowledgeRetrievalRepository;
import com.neversolvetwice.issue.ai.config.EmbeddingProperties;
import com.neversolvetwice.knowledge.model.EmbeddingResult;
import com.neversolvetwice.knowledge.repository.KnowledgeEmbeddingRepository;
import com.neversolvetwice.knowledge.entity.OutboxEvent;
import com.neversolvetwice.knowledge.service.OutboxEventClaimService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LearningProposalControllerIntegrationTest {

        @Container
        static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
                        DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                                        .asCompatibleSubstituteFor("postgres"))
                        .withDatabaseName("never_solve_it_twice_learning_test")
                        .withUsername("nst_app")
                        .withPassword("test-password");

        @DynamicPropertySource
        static void configureProperties(DynamicPropertyRegistry registry) {
                registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
                registry.add("spring.datasource.username", POSTGRES::getUsername);
                registry.add("spring.datasource.password", POSTGRES::getPassword);
                registry.add(
                                "security.jwt.secret",
                                () -> "MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDE=");
                registry.add("ai.embedding.enabled", () -> "true");
                registry.add("ai.embedding.provider", () -> "test");
                registry.add("ai.embedding.base-url", () -> "https://api.example.com/v1");
                registry.add("ai.embedding.api-key", () -> "test-api-key");
                registry.add("ai.embedding.model", () -> "test-embedding-v1");
                registry.add("ai.embedding.dimensions", () -> "3");
                registry.add("ai.worker.enabled", () -> "false");
                registry.add("knowledge.worker.enabled", () -> "false");
        }

        @Autowired
        private TestRestTemplate restTemplate;

        @Autowired
        private JdbcTemplate jdbcTemplate;

        @Autowired
        private EmbeddingProperties embeddingProperties;

        @Autowired
        private KnowledgeEmbeddingRepository knowledgeEmbeddingRepository;

        @Autowired
        private OutboxEventClaimService outboxEventClaimService;

        @Autowired
        private KnowledgeRetrievalRepository knowledgeRetrievalRepository;

        @MockitoBean
        private EmbeddingPort embeddingPort;

        private Map<String, String> registerAndLogin() {
                String email = "learning-" + UUID.randomUUID() + "@example.com";
                String password = "StrongPassword123!";

                ResponseEntity<Map> registration = restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                Map.of(
                                                "email", email,
                                                "password", password,
                                                "displayName", "Learning Integration User"),
                                Map.class);

                assertThat(registration.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(registration.getBody()).isNotNull();

                String userId = registration.getBody().get("id").toString();

                ResponseEntity<Map> login = restTemplate.postForEntity(
                                "/api/v1/auth/login",
                                Map.of(
                                                "email", email,
                                                "password", password),
                                Map.class);

                assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(login.getBody()).isNotNull();

                return Map.of(
                                "userId", userId,
                                "accessToken", login.getBody().get("accessToken").toString());
        }

        private String createOrganization(Map<String, String> user) {
                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "name", "Learning Test Organization",
                                                                "slug", "learning-org-" + UUID.randomUUID()),
                                                createAuthHeaders(user.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                return response.getBody().get("id").toString();
        }

        private String createProject(
                        String organizationId,
                        String accessToken) {

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/projects",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "name", "Learning Test Project",
                                                                "slug", "learning-project-" + UUID.randomUUID(),
                                                                "description",
                                                                "Project for learning integration tests"),
                                                createAuthHeaders(accessToken)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                return response.getBody().get("id").toString();
        }

        private void addOrganizationMembership(
                        String organizationId,
                        Map<String, String> user) {

                jdbcTemplate.update(
                                """
                                                INSERT INTO organization_memberships (
                                                    id, organization_id, user_id, role, created_at
                                                )
                                                VALUES (?, ?, ?, 'ORG_MEMBER', CURRENT_TIMESTAMP)
                                                """,
                                UUID.randomUUID(),
                                UUID.fromString(organizationId),
                                UUID.fromString(user.get("userId")));
        }

        private void addProjectMembership(
                        String projectId,
                        Map<String, String> user,
                        String role,
                        boolean canReview) {

                jdbcTemplate.update(
                                """
                                                INSERT INTO project_memberships (
                                                    id, project_id, user_id, role, can_review, created_at
                                                )
                                                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                                                """,
                                UUID.randomUUID(),
                                UUID.fromString(projectId),
                                UUID.fromString(user.get("userId")),
                                role,
                                canReview);
        }

        private HttpHeaders createAuthHeaders(String accessToken) {
                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(accessToken);
                headers.setContentType(MediaType.APPLICATION_JSON);
                return headers;
        }

        private HttpHeaders createIfMatchHeaders(String accessToken, long expectedVersion) {
                HttpHeaders headers = createAuthHeaders(accessToken);
                headers.set("If-Match", "\"" + expectedVersion + "\"");
                return headers;
        }

        private String issueUrl(String organizationId, String projectId) {
                return "/api/v1/organizations/" + organizationId
                                + "/projects/" + projectId + "/issues";
        }

        private String resolutionUrl(
                        String organizationId,
                        String projectId,
                        String issueId) {

                return issueUrl(organizationId, projectId)
                                + "/" + issueId + "/resolutions";
        }

        private String proposalUrl(String organizationId, String projectId) {
                return "/api/v1/organizations/" + organizationId
                                + "/projects/" + projectId + "/learning-proposals";
        }

        private String verificationUrl(
                        String organizationId,
                        String projectId,
                        String issueId,
                        String resolutionId) {

                return resolutionUrl(organizationId, projectId, issueId)
                                + "/" + resolutionId + "/verifications";
        }

        private String submitForVerificationUrl(
                        String organizationId,
                        String projectId,
                        String issueId,
                        String resolutionId) {

                return resolutionUrl(organizationId, projectId, issueId)
                                + "/" + resolutionId + "/submit-for-verification";
        }

        private Map<String, String> validIssueRequest() {
                return Map.of(
                                "title", "Incorrect premium calculation",
                                "description", "The premium calculation produces an incorrect amount.",
                                "component", "premium",
                                "errorSignature", "PREMIUM_CALCULATION_ERROR",
                                "environment", "Production",
                                "affectedVersion", "1.0.0");
        }

        private Map<String, String> validResolutionRequest() {
                return Map.of(
                                "changeSummary", "Fixed incorrect premium calculation",
                                "resolutionSteps",
                                "Updated the calculation logic and added regression coverage.");
        }

        private Map<String, String> validVerificationRequest() {
                return Map.of(
                                "method", "AUTOMATED_TEST",
                                "outcome", "SUCCESS",
                                "evidenceSummary", "Regression tests passed successfully.",
                                "evidenceReference", "CI-BUILD-LEARNING-123");
        }

        private Map<String, Object> validProposalRequest(String sourceResolutionId) {
                return new LinkedHashMap<>(Map.ofEntries(
                                Map.entry("sourceResolutionId", sourceResolutionId),
                                Map.entry("problem", "Incorrect premium calculation"),
                                Map.entry("symptoms", "The calculated premium is higher than expected."),
                                Map.entry("component", "premium"),
                                Map.entry("rootCause", "Incorrect rate application"),
                                Map.entry("resolutionSteps", "Updated the calculation logic."),
                                Map.entry("preconditions", "A valid policy exists."),
                                Map.entry("affectedVersions", List.of("1.0.0")),
                                Map.entry("verification", "Regression tests passed."),
                                Map.entry("limitations", "Applies to the affected premium calculation."),
                                Map.entry("rollback", "Restore the previous calculation rule."),
                                Map.entry("tags", List.of("premium", "calculation"))));
        }

        private String createIssue(
                        String organizationId,
                        String projectId,
                        String accessToken) {

                ResponseEntity<Map> response = restTemplate.exchange(
                                issueUrl(organizationId, projectId),
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                validIssueRequest(),
                                                createAuthHeaders(accessToken)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                return response.getBody().get("id").toString();
        }

        private String createResolution(
                        String organizationId,
                        String projectId,
                        String issueId,
                        String accessToken) {

                ResponseEntity<Map> response = restTemplate.exchange(
                                resolutionUrl(organizationId, projectId, issueId),
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                validResolutionRequest(),
                                                createAuthHeaders(accessToken)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                return response.getBody().get("id").toString();
        }

        private String createVerifiedResolution(
                        String organizationId,
                        String projectId,
                        String issueId,
                        String authorAccessToken,
                        String reviewerAccessToken) {

                String resolutionId = createResolution(
                                organizationId,
                                projectId,
                                issueId,
                                authorAccessToken);

                ResponseEntity<Map> submitResponse = restTemplate.exchange(
                                submitForVerificationUrl(
                                                organizationId, projectId, issueId, resolutionId),
                                HttpMethod.POST,
                                new HttpEntity<>(createAuthHeaders(authorAccessToken)),
                                Map.class);

                assertThat(submitResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(submitResponse.getBody().get("status"))
                                .isEqualTo("PENDING_VERIFICATION");

                ResponseEntity<Map> verificationResponse = restTemplate.exchange(
                                verificationUrl(
                                                organizationId, projectId, issueId, resolutionId),
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                validVerificationRequest(),
                                                createAuthHeaders(reviewerAccessToken)),
                                Map.class);

                assertThat(verificationResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(verificationResponse.getBody().get("status"))
                                .isEqualTo("VERIFIED");

                return resolutionId;
        }

        private ResponseEntity<Map> createProposal(
                        String organizationId,
                        String projectId,
                        String resolutionId,
                        String accessToken) {

                return restTemplate.exchange(
                                proposalUrl(organizationId, projectId),
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                validProposalRequest(resolutionId),
                                                createAuthHeaders(accessToken)),
                                Map.class);
        }

        private void approveAndIndexForRetrievalTest(
                        Map<String, String> fixture,
                        String contentHash) {

                submitDraftForReview(fixture);

                ResponseEntity<Map> approvalResponse = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for retrieval test."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approvalResponse.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET indexing_status = 'INDEXED'
                                                WHERE id = ?
                                                """,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                UUID.fromString(fixture.get("proposalId")),
                                UUID.fromString(fixture.get("organizationId")),
                                UUID.fromString(fixture.get("projectId")),
                                1,
                                "test:test-embedding-v1",
                                3,
                                contentHash,
                                new EmbeddingResult(List.of(0.1, 0.2, 0.3))))
                                .isEqualTo(1);
        }

        @Test
        void shouldAllowContributorToCreateProposalFromVerifiedResolution() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> contributor = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, contributor);
                addOrganizationMembership(organizationId, reviewer);

                String projectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                addProjectMembership(
                                projectId, contributor, "PROJECT_CONTRIBUTOR", false);

                addProjectMembership(
                                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                String issueId = createIssue(
                                organizationId,
                                projectId,
                                contributor.get("accessToken"));

                String resolutionId = createVerifiedResolution(
                                organizationId,
                                projectId,
                                issueId,
                                contributor.get("accessToken"),
                                reviewer.get("accessToken"));

                ResponseEntity<Map> response = createProposal(
                                organizationId,
                                projectId,
                                resolutionId,
                                contributor.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                Map proposal = response.getBody();

                assertThat(proposal.get("organizationId")).isEqualTo(organizationId);
                assertThat(proposal.get("projectId")).isEqualTo(projectId);
                assertThat(proposal.get("sourceResolutionId")).isEqualTo(resolutionId);
                assertThat(proposal.get("proposerId")).isEqualTo(contributor.get("userId"));

                assertThat(proposal.get("problem"))
                                .isEqualTo("Incorrect premium calculation");

                assertThat(proposal.get("lifecycleStatus")).isEqualTo("DRAFT");
                assertThat(proposal.get("indexingStatus")).isEqualTo("PENDING");
                assertThat(proposal.get("revision")).isEqualTo(1);
                assertThat(proposal.get("version")).isEqualTo(0);
        }

        @Test
        void shouldAllowMaintainerToCreateProposalWithoutReviewPermission() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> maintainer = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, maintainer);
                addOrganizationMembership(organizationId, reviewer);

                String projectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                addProjectMembership(
                                projectId, maintainer, "PROJECT_MAINTAINER", false);

                addProjectMembership(
                                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                String issueId = createIssue(
                                organizationId,
                                projectId,
                                maintainer.get("accessToken"));

                String resolutionId = createVerifiedResolution(
                                organizationId,
                                projectId,
                                issueId,
                                maintainer.get("accessToken"),
                                reviewer.get("accessToken"));

                ResponseEntity<Map> response = createProposal(
                                organizationId,
                                projectId,
                                resolutionId,
                                maintainer.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("proposerId"))
                                .isEqualTo(maintainer.get("userId"));
        }

        @Test
        void shouldForbidProjectViewerFromCreatingProposal() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> viewer = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, viewer);
                addOrganizationMembership(organizationId, reviewer);

                String projectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                addProjectMembership(
                                projectId, viewer, "PROJECT_VIEWER", false);

                addProjectMembership(
                                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                String issueId = createIssue(
                                organizationId,
                                projectId,
                                owner.get("accessToken"));

                String resolutionId = createVerifiedResolution(
                                organizationId,
                                projectId,
                                issueId,
                                owner.get("accessToken"),
                                reviewer.get("accessToken"));

                ResponseEntity<Map> response = createProposal(
                                organizationId,
                                projectId,
                                resolutionId,
                                viewer.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldForbidOrganizationMemberWithoutProjectMembership() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> organizationMember = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, organizationMember);
                addOrganizationMembership(organizationId, reviewer);

                String projectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                addProjectMembership(
                                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                String issueId = createIssue(
                                organizationId,
                                projectId,
                                owner.get("accessToken"));

                String resolutionId = createVerifiedResolution(
                                organizationId,
                                projectId,
                                issueId,
                                owner.get("accessToken"),
                                reviewer.get("accessToken"));

                ResponseEntity<Map> response = createProposal(
                                organizationId,
                                projectId,
                                resolutionId,
                                organizationMember.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldRejectProposalFromUnverifiedResolution() {
                Map<String, String> owner = registerAndLogin();

                String organizationId = createOrganization(owner);
                String projectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                String issueId = createIssue(
                                organizationId,
                                projectId,
                                owner.get("accessToken"));

                String resolutionId = createResolution(
                                organizationId,
                                projectId,
                                issueId,
                                owner.get("accessToken"));

                ResponseEntity<Map> response = createProposal(
                                organizationId,
                                projectId,
                                resolutionId,
                                owner.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

                Integer proposalCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM learning_proposals
                                                WHERE source_resolution_id = ?
                                                """,
                                Integer.class,
                                UUID.fromString(resolutionId));

                assertThat(proposalCount).isZero();
        }

        @Test
        void shouldReturn404WhenResolutionBelongsToAnotherProject() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, reviewer);

                String firstProjectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                String secondProjectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                addProjectMembership(
                                firstProjectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                addProjectMembership(
                                secondProjectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                String issueId = createIssue(
                                organizationId,
                                secondProjectId,
                                owner.get("accessToken"));

                String resolutionId = createVerifiedResolution(
                                organizationId,
                                secondProjectId,
                                issueId,
                                owner.get("accessToken"),
                                reviewer.get("accessToken"));

                ResponseEntity<Map> response = createProposal(
                                organizationId,
                                firstProjectId,
                                resolutionId,
                                owner.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        @Test
        void shouldRejectProposalCreationForArchivedProject() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, reviewer);

                String projectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                addProjectMembership(
                                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                String issueId = createIssue(
                                organizationId,
                                projectId,
                                owner.get("accessToken"));

                String resolutionId = createVerifiedResolution(
                                organizationId,
                                projectId,
                                issueId,
                                owner.get("accessToken"),
                                reviewer.get("accessToken"));

                jdbcTemplate.update(
                                "UPDATE projects SET status = 'ARCHIVED' WHERE id = ?",
                                UUID.fromString(projectId));

                ResponseEntity<Map> response = createProposal(
                                organizationId,
                                projectId,
                                resolutionId,
                                owner.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        @Test
        void shouldReturn400WhenProposalProblemIsBlank() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, reviewer);

                String projectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                addProjectMembership(
                                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                String issueId = createIssue(
                                organizationId,
                                projectId,
                                owner.get("accessToken"));

                String resolutionId = createVerifiedResolution(
                                organizationId,
                                projectId,
                                issueId,
                                owner.get("accessToken"),
                                reviewer.get("accessToken"));

                Map<String, Object> invalidRequest = validProposalRequest(resolutionId);

                invalidRequest.put("problem", " ");

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalUrl(organizationId, projectId),
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                invalidRequest,
                                                createAuthHeaders(owner.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("BAD_REQUEST");
        }

        @Test
        void shouldReturn401WhenCreatingProposalWithoutAuthentication() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, reviewer);

                String projectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                addProjectMembership(
                                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                String issueId = createIssue(
                                organizationId,
                                projectId,
                                owner.get("accessToken"));

                String resolutionId = createVerifiedResolution(
                                organizationId,
                                projectId,
                                issueId,
                                owner.get("accessToken"),
                                reviewer.get("accessToken"));

                ResponseEntity<Map> response = restTemplate.postForEntity(
                                proposalUrl(organizationId, projectId),
                                validProposalRequest(resolutionId),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        private Map<String, String> createDraftProposalFixture() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, reviewer);

                String projectId = createProject(
                                organizationId,
                                owner.get("accessToken"));

                addProjectMembership(
                                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

                return createDraftProposalFixture(
                                organizationId,
                                projectId,
                                owner.get("accessToken"),
                                reviewer.get("accessToken"),
                                reviewer.get("userId"));
        }

        private Map<String, String> createDraftProposalFixture(
                        String organizationId,
                        String projectId,
                        String ownerToken,
                        String reviewerToken,
                        String reviewerId) {
                String issueId = createIssue(
                                organizationId,
                                projectId,
                                ownerToken);

                String resolutionId = createVerifiedResolution(
                                organizationId,
                                projectId,
                                issueId,
                                ownerToken,
                                reviewerToken);

                ResponseEntity<Map> proposalResponse = createProposal(
                                organizationId,
                                projectId,
                                resolutionId,
                                ownerToken);

                assertThat(proposalResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);

                return Map.of(
                                "organizationId", organizationId,
                                "projectId", projectId,
                                "proposalId", proposalResponse.getBody().get("id").toString(),
                                "ownerToken", ownerToken,
                                "reviewerToken", reviewerToken,
                                "reviewerId", reviewerId);
        }

        private String proposalDetailUrl(Map<String, String> fixture) {
                return proposalUrl(
                                fixture.get("organizationId"),
                                fixture.get("projectId"))
                                + "/" + fixture.get("proposalId");
        }

        private String reviewHistoryUrl(Map<String, String> fixture) {
                return proposalDetailUrl(fixture) + "/reviews";
        }

        private Map<String, Object> validUpdateRequest() {
                Map<String, Object> request = validProposalRequest("unused-resolution-id");

                request.remove("sourceResolutionId");
                request.put("problem", "Incorrect renewal premium calculation.");

                return request;
        }

        private Map<String, Object> unchangedUpdateRequest() {
                Map<String, Object> request = validProposalRequest("unused-resolution-id");

                request.remove("sourceResolutionId");

                return request;
        }

        @Test
        void shouldAllowProposerToUpdateDraftProposal() {
                Map<String, String> fixture = createDraftProposalFixture();

                HttpHeaders headers = createAuthHeaders(fixture.get("ownerToken"));
                headers.set("If-Match", "\"0\"");

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.PATCH,
                                new HttpEntity<>(validUpdateRequest(), headers),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody().get("problem"))
                                .isEqualTo("Incorrect renewal premium calculation.");

                assertThat(response.getBody().get("revision")).isEqualTo(2);
                assertThat(response.getBody().get("version")).isEqualTo(1);
                assertThat(response.getBody().get("lifecycleStatus")).isEqualTo("DRAFT");

                assertThat(response.getHeaders().getETag()).isEqualTo("\"1\"");
        }

        @Test
        void shouldRequireIfMatchWhenUpdatingProposal() {
                Map<String, String> fixture = createDraftProposalFixture();

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.PATCH,
                                new HttpEntity<>(
                                                validUpdateRequest(),
                                                createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.PRECONDITION_REQUIRED);
        }

        @Test
        void shouldRejectStaleProposalVersion() {
                Map<String, String> fixture = createDraftProposalFixture();

                HttpHeaders headers = createAuthHeaders(fixture.get("ownerToken"));
                headers.set("If-Match", "\"99\"");

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.PATCH,
                                new HttpEntity<>(validUpdateRequest(), headers),
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.PRECONDITION_FAILED);
        }

        @Test
        void shouldRejectProposalUpdateWithoutContentChanges() {
                Map<String, String> fixture = createDraftProposalFixture();

                HttpHeaders headers = createAuthHeaders(fixture.get("ownerToken"));
                headers.set("If-Match", "\"0\"");

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.PATCH,
                                new HttpEntity<>(unchangedUpdateRequest(), headers),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

                Integer revision = jdbcTemplate.queryForObject(
                                "SELECT revision FROM learning_proposals WHERE id = ?",
                                Integer.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(revision).isEqualTo(1);
        }

        @Test
        void shouldForbidAnotherProjectMemberFromEditingProposal() {
                Map<String, String> fixture = createDraftProposalFixture();

                HttpHeaders headers = createAuthHeaders(fixture.get("reviewerToken"));
                headers.set("If-Match", "\"0\"");

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.PATCH,
                                new HttpEntity<>(validUpdateRequest(), headers),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldReturnChangesRequestedProposalToDraftAfterEditing() {
                Map<String, String> fixture = createDraftProposalFixture();

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET lifecycle_status = 'CHANGES_REQUESTED'
                                                WHERE id = ?
                                                """,
                                UUID.fromString(fixture.get("proposalId")));

                HttpHeaders headers = createAuthHeaders(fixture.get("ownerToken"));
                headers.set("If-Match", "\"0\"");

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.PATCH,
                                new HttpEntity<>(validUpdateRequest(), headers),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody().get("lifecycleStatus")).isEqualTo("DRAFT");
                assertThat(response.getBody().get("revision")).isEqualTo(2);
                assertThat(response.getBody().get("version")).isEqualTo(1);
        }

        private String submitProposalUrl(Map<String, String> fixture) {
                return proposalDetailUrl(fixture) + "/submit";
        }

        private void submitDraftForReview(Map<String, String> fixture) {
                ResponseEntity<Map> response = restTemplate.exchange(
                                submitProposalUrl(fixture),
                                HttpMethod.POST,
                                new HttpEntity<>(createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("lifecycleStatus"))
                                .isEqualTo("PENDING_REVIEW");
        }

        @Test
        void shouldAllowProposerToSubmitDraftProposalForReview() {
                Map<String, String> fixture = createDraftProposalFixture();

                ResponseEntity<Map> response = restTemplate.exchange(
                                submitProposalUrl(fixture),
                                HttpMethod.POST,
                                new HttpEntity<>(createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody().get("lifecycleStatus"))
                                .isEqualTo("PENDING_REVIEW");

                assertThat(response.getBody().get("revision")).isEqualTo(1);
                assertThat(response.getBody().get("version")).isEqualTo(1);
                assertThat(response.getHeaders().getETag()).isEqualTo("\"1\"");
        }

        @Test
        void shouldForbidAnotherProjectMemberFromSubmittingProposal() {
                Map<String, String> fixture = createDraftProposalFixture();

                ResponseEntity<Map> response = restTemplate.exchange(
                                submitProposalUrl(fixture),
                                HttpMethod.POST,
                                new HttpEntity<>(createAuthHeaders(fixture.get("reviewerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

                String lifecycleStatus = jdbcTemplate.queryForObject(
                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                String.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(lifecycleStatus).isEqualTo("DRAFT");
        }

        @Test
        void shouldRejectSubmissionWhenProposalIsChangesRequested() {
                Map<String, String> fixture = createDraftProposalFixture();

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET lifecycle_status = 'CHANGES_REQUESTED'
                                                WHERE id = ?
                                                """,
                                UUID.fromString(fixture.get("proposalId")));

                ResponseEntity<Map> response = restTemplate.exchange(
                                submitProposalUrl(fixture),
                                HttpMethod.POST,
                                new HttpEntity<>(createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

                String lifecycleStatus = jdbcTemplate.queryForObject(
                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                String.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(lifecycleStatus).isEqualTo("CHANGES_REQUESTED");
        }

        @Test
        void shouldRejectProposalSubmissionForArchivedProject() {
                Map<String, String> fixture = createDraftProposalFixture();

                jdbcTemplate.update(
                                "UPDATE projects SET status = 'ARCHIVED' WHERE id = ?",
                                UUID.fromString(fixture.get("projectId")));

                ResponseEntity<Map> response = restTemplate.exchange(
                                submitProposalUrl(fixture),
                                HttpMethod.POST,
                                new HttpEntity<>(createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        @Test
        void shouldAllowReviewerToRequestChanges() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                String comments = "Please clarify the preconditions and affected versions.";

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/request-changes",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", comments),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody().get("lifecycleStatus"))
                                .isEqualTo("CHANGES_REQUESTED");
                assertThat(response.getBody().get("revision")).isEqualTo(1);
                assertThat(response.getBody().get("version")).isEqualTo(2);

                Map<String, Object> review = jdbcTemplate.queryForMap(
                                """
                                                SELECT action, reviewer_id, comments, proposal_revision
                                                FROM learning_reviews
                                                WHERE learning_id = ?
                                                """,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(review.get("action")).isEqualTo("CHANGES_REQUESTED");
                assertThat(review.get("reviewer_id").toString())
                                .isEqualTo(fixture.get("reviewerId"));
                assertThat(review.get("comments")).isEqualTo(comments);
                assertThat(review.get("proposal_revision")).isEqualTo(1);
        }

        @Test
        void shouldAllowReviewerToRejectProposal() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                String comments = "The proposed solution is incomplete.";

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/reject",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", comments),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody().get("lifecycleStatus"))
                                .isEqualTo("REJECTED");
                assertThat(response.getBody().get("revision")).isEqualTo(1);
                assertThat(response.getBody().get("version")).isEqualTo(2);

                Map<String, Object> review = jdbcTemplate.queryForMap(
                                """
                                                SELECT action, reviewer_id, comments, proposal_revision
                                                FROM learning_reviews
                                                WHERE learning_id = ?
                                                """,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(review.get("action")).isEqualTo("REJECTED");
                assertThat(review.get("reviewer_id").toString())
                                .isEqualTo(fixture.get("reviewerId"));
                assertThat(review.get("comments")).isEqualTo(comments);
                assertThat(review.get("proposal_revision")).isEqualTo(1);
        }

        @Test
        void shouldForbidProposerFromRequestingChangesToOwnProposal() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/request-changes",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Please revise this proposal."),
                                                createIfMatchHeaders(fixture.get("ownerToken"), 1L)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

                String lifecycleStatus = jdbcTemplate.queryForObject(
                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                String.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(lifecycleStatus).isEqualTo("PENDING_REVIEW");

                Integer reviewCount = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ?",
                                Integer.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(reviewCount).isZero();
        }

        @Test
        void shouldForbidProjectContributorWithoutReviewPermissionFromRequestingChanges() {
                Map<String, String> fixture = createDraftProposalFixture();
                Map<String, String> contributor = registerAndLogin();

                addOrganizationMembership(fixture.get("organizationId"), contributor);
                addProjectMembership(
                                fixture.get("projectId"),
                                contributor,
                                "PROJECT_CONTRIBUTOR",
                                false);

                submitDraftForReview(fixture);

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/request-changes",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Please revise this proposal."),
                                                createIfMatchHeaders(contributor.get("accessToken"), 1L)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

                String lifecycleStatus = jdbcTemplate.queryForObject(
                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                String.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(lifecycleStatus).isEqualTo("PENDING_REVIEW");
        }

        @Test
        void shouldRejectReviewWhenProposalIsNotPendingReview() {
                Map<String, String> fixture = createDraftProposalFixture();

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/reject",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "This proposal is incomplete."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 0L)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

                String lifecycleStatus = jdbcTemplate.queryForObject(
                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                String.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(lifecycleStatus).isEqualTo("DRAFT");

                Integer reviewCount = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ?",
                                Integer.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(reviewCount).isZero();
        }

        @Test
        void shouldAllowContributorWithoutReviewPermissionToReadReviewHistory() {
                Map<String, String> fixture = createDraftProposalFixture();
                Map<String, String> contributor = registerAndLogin();

                addOrganizationMembership(fixture.get("organizationId"), contributor);
                addProjectMembership(
                                fixture.get("projectId"),
                                contributor,
                                "PROJECT_CONTRIBUTOR",
                                false);

                submitDraftForReview(fixture);

                restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/request-changes",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Please clarify the root cause."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                ResponseEntity<List> response = restTemplate.exchange(
                                reviewHistoryUrl(fixture),
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(contributor.get("accessToken"))),
                                List.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).hasSize(1);
                assertThat(((Map) response.getBody().get(0)).get("action"))
                                .isEqualTo("CHANGES_REQUESTED");
        }

        @Test
        void shouldAllowProjectViewerToReadReviewHistory() {
                Map<String, String> fixture = createDraftProposalFixture();
                Map<String, String> viewer = registerAndLogin();

                addOrganizationMembership(fixture.get("organizationId"), viewer);
                addProjectMembership(
                                fixture.get("projectId"),
                                viewer,
                                "PROJECT_VIEWER",
                                false);

                submitDraftForReview(fixture);

                restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/reject",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "The proposed solution is incomplete."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                ResponseEntity<List> response = restTemplate.exchange(
                                reviewHistoryUrl(fixture),
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(viewer.get("accessToken"))),
                                List.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).hasSize(1);
                assertThat(((Map) response.getBody().get(0)).get("action"))
                                .isEqualTo("REJECTED");
        }

        @Test
        void shouldForbidUserWithoutProjectMembershipFromReadingReviewHistory() {
                Map<String, String> fixture = createDraftProposalFixture();
                Map<String, String> organizationMember = registerAndLogin();

                addOrganizationMembership(
                                fixture.get("organizationId"),
                                organizationMember);

                ResponseEntity<Map> response = restTemplate.exchange(
                                reviewHistoryUrl(fixture),
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(organizationMember.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldReturn404WhenProposalBelongsToAnotherProject() {
                Map<String, String> fixture = createDraftProposalFixture();

                String secondProjectId = createProject(
                                fixture.get("organizationId"),
                                fixture.get("ownerToken"));

                String url = proposalUrl(
                                fixture.get("organizationId"),
                                secondProjectId)
                                + "/" + fixture.get("proposalId") + "/reviews";

                ResponseEntity<Map> response = restTemplate.exchange(
                                url,
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        @Test
        void shouldAllowReadingReviewHistoryForArchivedProject() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/request-changes",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Please add more verification details."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                jdbcTemplate.update(
                                "UPDATE projects SET status = 'ARCHIVED' WHERE id = ?",
                                UUID.fromString(fixture.get("projectId")));

                ResponseEntity<List> response = restTemplate.exchange(
                                reviewHistoryUrl(fixture),
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(fixture.get("reviewerToken"))),
                                List.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).hasSize(1);
        }

        @Test
        void shouldReturnReviewHistoryNewestFirst() {
                Map<String, String> fixture = createDraftProposalFixture();

                // First review: request changes.
                submitDraftForReview(fixture);

                ResponseEntity<Map> firstReview = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/request-changes",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Please clarify the root cause."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(firstReview.getStatusCode()).isEqualTo(HttpStatus.OK);

                // Proposer updates the proposal and submits it again.
                HttpHeaders updateHeaders = createAuthHeaders(fixture.get("ownerToken"));
                updateHeaders.set("If-Match", "\"2\"");

                ResponseEntity<Map> updateResponse = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.PATCH,
                                new HttpEntity<>(validUpdateRequest(), updateHeaders),
                                Map.class);

                assertThat(updateResponse.getStatusCode()).isEqualTo(HttpStatus.OK);

                submitDraftForReview(fixture);

                // Second review: reject the proposal.
                ResponseEntity<Map> secondReview = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/reject",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "The revised solution is still incomplete."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 4L)),
                                Map.class);

                assertThat(secondReview.getStatusCode()).isEqualTo(HttpStatus.OK);

                ResponseEntity<List> response = restTemplate.exchange(
                                reviewHistoryUrl(fixture),
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(fixture.get("reviewerToken"))),
                                List.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).hasSize(2);

                Map newestReview = (Map) response.getBody().get(0);
                Map olderReview = (Map) response.getBody().get(1);

                assertThat(newestReview.get("action")).isEqualTo("REJECTED");
                assertThat(olderReview.get("action")).isEqualTo("CHANGES_REQUESTED");

                assertThat(newestReview.get("createdAt").toString())
                                .isGreaterThanOrEqualTo(olderReview.get("createdAt").toString());
        }

        @Test
        void shouldReturnEmptyReviewHistoryWhenProposalHasNotBeenReviewed() {
                Map<String, String> fixture = createDraftProposalFixture();

                ResponseEntity<List> response = restTemplate.exchange(
                                reviewHistoryUrl(fixture),
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(fixture.get("ownerToken"))),
                                List.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isEmpty();
        }

        @Test
        void shouldApproveProposalAndCreateIndexingOutboxEvent() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                String comments = "Approved after reviewing the proposed solution.";

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", comments),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody().get("lifecycleStatus"))
                                .isEqualTo("APPROVED");
                assertThat(response.getBody().get("indexingStatus"))
                                .isEqualTo("PENDING");
                assertThat(response.getBody().get("revision")).isEqualTo(1);
                assertThat(response.getBody().get("version")).isEqualTo(2);
                assertThat(response.getHeaders().getETag()).isEqualTo("\"2\"");

                Map<String, Object> review = jdbcTemplate.queryForMap(
                                """
                                                SELECT action, reviewer_id, comments, proposal_revision
                                                FROM learning_reviews
                                                WHERE learning_id = ?
                                                """,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(review.get("action")).isEqualTo("APPROVED");
                assertThat(review.get("reviewer_id").toString())
                                .isEqualTo(fixture.get("reviewerId"));
                assertThat(review.get("comments")).isEqualTo(comments);
                assertThat(review.get("proposal_revision")).isEqualTo(1);

                Map<String, Object> outboxEvent = jdbcTemplate.queryForMap(
                                """
                                                SELECT aggregate_type, aggregate_revision, event_type,
                                                       embedding_model_id, attempts, processed_at
                                                FROM outbox_events
                                                WHERE aggregate_id = ?
                                                """,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(outboxEvent.get("aggregate_type")).isEqualTo("LEARNING");
                assertThat(outboxEvent.get("aggregate_revision")).isEqualTo(1);
                assertThat(outboxEvent.get("event_type")).isEqualTo("INDEX_LEARNING");
                assertThat(outboxEvent.get("embedding_model_id"))
                                .isEqualTo("test:test-embedding-v1");
                assertThat(outboxEvent.get("attempts")).isEqualTo(0);
                assertThat(outboxEvent.get("processed_at")).isNull();

                Integer outboxEventCount = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = ?",
                                Integer.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(outboxEventCount).isEqualTo(1);
        }

        @Test
        void shouldRejectApprovalWhenProposerApprovesOwnProposal() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Attempting self-approval."),
                                                createIfMatchHeaders(fixture.get("ownerToken"), 1L)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

                Integer outboxEventCount = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = ?",
                                Integer.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(outboxEventCount).isZero();

                String lifecycleStatus = jdbcTemplate.queryForObject(
                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                String.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(lifecycleStatus).isEqualTo("PENDING_REVIEW");
        }

        @Test
        void shouldRejectApprovalWhenReviewerDoesNotHaveReviewPermission() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                Map<String, String> contributor = registerAndLogin();

                addOrganizationMembership(fixture.get("organizationId"), contributor);
                addProjectMembership(
                                fixture.get("projectId"),
                                contributor,
                                "PROJECT_CONTRIBUTOR",
                                false);

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Attempting approval without permission."),
                                                createIfMatchHeaders(contributor.get("accessToken"), 1L)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

                Integer outboxEventCount = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = ?",
                                Integer.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(outboxEventCount).isZero();

                String lifecycleStatus = jdbcTemplate.queryForObject(
                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                String.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(lifecycleStatus).isEqualTo("PENDING_REVIEW");
        }

        @Test
        void shouldRejectApprovalWhenEmbeddingIsDisabled() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                boolean previousEnabled = embeddingProperties.isEnabled();
                embeddingProperties.setEnabled(false);

                try {
                        ResponseEntity<Map> response = restTemplate.exchange(
                                        proposalDetailUrl(fixture) + "/approve",
                                        HttpMethod.POST,
                                        new HttpEntity<>(
                                                        Map.of("comments",
                                                                        "Approval attempted while embedding is disabled."),
                                                        createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                        Map.class);

                        assertThat(response.getStatusCode())
                                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);

                        String lifecycleStatus = jdbcTemplate.queryForObject(
                                        "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                        String.class,
                                        UUID.fromString(fixture.get("proposalId")));

                        assertThat(lifecycleStatus).isEqualTo("PENDING_REVIEW");

                        Integer reviewCount = jdbcTemplate.queryForObject(
                                        "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ?",
                                        Integer.class,
                                        UUID.fromString(fixture.get("proposalId")));

                        assertThat(reviewCount).isEqualTo(0);

                        Integer outboxEventCount = jdbcTemplate.queryForObject(
                                        "SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = ?",
                                        Integer.class,
                                        UUID.fromString(fixture.get("proposalId")));

                        assertThat(outboxEventCount).isZero();
                } finally {
                        embeddingProperties.setEnabled(previousEnabled);
                }
        }

        @Test
        void shouldClaimOutboxEventsConcurrentlyWithoutDuplicates() throws Exception {
                jdbcTemplate.update("""
                                UPDATE outbox_events
                                SET next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '1 day'
                                WHERE processed_at IS NULL
                                """);

                Map<String, String> firstFixture = createDraftProposalFixture();
                submitDraftForReview(firstFixture);

                ResponseEntity<Map> firstApproval = restTemplate.exchange(
                                proposalDetailUrl(firstFixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for concurrency test."),
                                                createIfMatchHeaders(firstFixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(firstApproval.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                Map<String, String> secondFixture = createDraftProposalFixture();
                submitDraftForReview(secondFixture);

                ResponseEntity<Map> secondApproval = restTemplate.exchange(
                                proposalDetailUrl(secondFixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for concurrency test."),
                                                createIfMatchHeaders(secondFixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(secondApproval.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                UUID firstProposalId = UUID.fromString(firstFixture.get("proposalId"));
                UUID secondProposalId = UUID.fromString(secondFixture.get("proposalId"));

                ExecutorService executor = Executors.newFixedThreadPool(2);
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);

                try {
                        Future<Optional<OutboxEvent>> firstClaim = executor.submit(() -> {
                                ready.countDown();

                                if (!start.await(10, TimeUnit.SECONDS)) {
                                        throw new IllegalStateException(
                                                        "Timed out waiting to start first worker.");
                                }

                                return outboxEventClaimService.claimNext(Duration.ofMinutes(2));
                        });

                        Future<Optional<OutboxEvent>> secondClaim = executor.submit(() -> {
                                ready.countDown();

                                if (!start.await(10, TimeUnit.SECONDS)) {
                                        throw new IllegalStateException(
                                                        "Timed out waiting to start second worker.");
                                }

                                return outboxEventClaimService.claimNext(Duration.ofMinutes(2));
                        });

                        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();

                        start.countDown();

                        assertThat(firstClaim.get(10, TimeUnit.SECONDS)).isPresent();
                        assertThat(secondClaim.get(10, TimeUnit.SECONDS)).isPresent();

                } finally {
                        executor.shutdownNow();
                }

                Integer leasedEventCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM outbox_events
                                                WHERE aggregate_id IN (?, ?)
                                                  AND lease_owner IS NOT NULL
                                                  AND lease_expires_at > CURRENT_TIMESTAMP
                                                """,
                                Integer.class,
                                firstProposalId,
                                secondProposalId);

                Integer distinctLeasedEventCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(DISTINCT aggregate_id)
                                                FROM outbox_events
                                                WHERE aggregate_id IN (?, ?)
                                                  AND lease_owner IS NOT NULL
                                                  AND lease_expires_at > CURRENT_TIMESTAMP
                                                """,
                                Integer.class,
                                firstProposalId,
                                secondProposalId);

                assertThat(leasedEventCount).isEqualTo(2);
                assertThat(distinctLeasedEventCount).isEqualTo(2);
        }

        @Test
        void shouldReclaimOutboxEventAfterLeaseExpires() {
                jdbcTemplate.update("""
                                UPDATE outbox_events
                                SET next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '1 day'
                                WHERE processed_at IS NULL
                                """);

                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                ResponseEntity<Map> approval = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for lease recovery test."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approval.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

                UUID proposalId = UUID.fromString(fixture.get("proposalId"));

                Optional<OutboxEvent> firstClaim = outboxEventClaimService.claimNext(Duration.ofMinutes(2));

                assertThat(firstClaim).isPresent();

                Map<String, Object> firstLease = jdbcTemplate.queryForMap(
                                """
                                                SELECT lease_owner, attempts
                                                FROM outbox_events
                                                WHERE aggregate_id = ?
                                                  AND processed_at IS NULL
                                                """,
                                proposalId);

                String firstOwner = (String) firstLease.get("lease_owner");
                assertThat(firstOwner).isNotBlank();
                assertThat(((Number) firstLease.get("attempts")).intValue()).isEqualTo(1);

                int expiredRows = jdbcTemplate.update(
                                """
                                                UPDATE outbox_events
                                                SET lease_expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second'
                                                WHERE aggregate_id = ?
                                                  AND processed_at IS NULL
                                                """,
                                proposalId);

                assertThat(expiredRows).isEqualTo(1);

                Optional<OutboxEvent> secondClaim = outboxEventClaimService.claimNext(Duration.ofMinutes(2));

                assertThat(secondClaim).isPresent();

                Map<String, Object> secondLease = jdbcTemplate.queryForMap(
                                """
                                                SELECT lease_owner, attempts, lease_expires_at
                                                FROM outbox_events
                                                WHERE aggregate_id = ?
                                                  AND processed_at IS NULL
                                                """,
                                proposalId);

                String secondOwner = (String) secondLease.get("lease_owner");

                assertThat(secondOwner).isNotBlank();
                assertThat(secondOwner).isNotEqualTo(firstOwner);
                assertThat(((Number) secondLease.get("attempts")).intValue()).isEqualTo(2);
                assertThat(secondLease.get("lease_expires_at")).isNotNull();
        }

        @Test
        void shouldNotClaimDeadLetteredOutboxEvent() {
                jdbcTemplate.update("""
                                UPDATE outbox_events
                                SET next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '1 day'
                                WHERE processed_at IS NULL
                                """);

                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                ResponseEntity<Map> approval = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for dead-letter test."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approval.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

                UUID proposalId = UUID.fromString(fixture.get("proposalId"));

                Optional<OutboxEvent> claim = outboxEventClaimService.claimNext(Duration.ofMinutes(2));

                assertThat(claim).isPresent();

                int deadLetteredRows = jdbcTemplate.update(
                                """
                                                UPDATE outbox_events
                                                SET dead_lettered_at = CURRENT_TIMESTAMP,
                                                    lease_owner = NULL,
                                                    lease_expires_at = NULL,
                                                    next_attempt_at = CURRENT_TIMESTAMP - INTERVAL '1 second'
                                                WHERE aggregate_id = ?
                                                  AND processed_at IS NULL
                                                """,
                                proposalId);

                assertThat(deadLetteredRows).isEqualTo(1);

                Map<String, Object> deadLetteredEvent = jdbcTemplate.queryForMap(
                                """
                                                SELECT attempts, dead_lettered_at, processed_at,
                                                       lease_owner, lease_expires_at
                                                FROM outbox_events
                                                WHERE aggregate_id = ?
                                                """,
                                proposalId);

                assertThat(((Number) deadLetteredEvent.get("attempts")).intValue())
                                .isEqualTo(1);
                assertThat(deadLetteredEvent.get("dead_lettered_at")).isNotNull();
                assertThat(deadLetteredEvent.get("processed_at")).isNull();
                assertThat(deadLetteredEvent.get("lease_owner")).isNull();
                assertThat(deadLetteredEvent.get("lease_expires_at")).isNull();

                Optional<com.neversolvetwice.knowledge.entity.ClaimedOutboxEvent> nextClaim = outboxEventClaimService
                                .claimNextForWorker(Duration.ofMinutes(2));

                assertThat(nextClaim).isEmpty();

                Integer attemptsAfterClaim = jdbcTemplate.queryForObject(
                                """
                                                SELECT attempts
                                                FROM outbox_events
                                                WHERE aggregate_id = ?
                                                """,
                                Integer.class,
                                proposalId);

                assertThat(attemptsAfterClaim).isEqualTo(1);
        }

        @Test
        void shouldPersistVectorAndPreventOlderRevisionFromOverwritingIt() {
                Map<String, String> fixture = createDraftProposalFixture();

                UUID learningId = UUID.fromString(fixture.get("proposalId"));
                UUID organizationId = UUID.fromString(fixture.get("organizationId"));
                UUID projectId = UUID.fromString(fixture.get("projectId"));

                String modelId = "test:test-embedding-v1";
                String contentHash = "a".repeat(64);

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId, organizationId, projectId, 1,
                                modelId, 3, contentHash,
                                new EmbeddingResult(List.of(0.1, 0.2, 0.3))))
                                .isEqualTo(1);

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId, organizationId, projectId, 1,
                                modelId, 3, contentHash,
                                new EmbeddingResult(List.of(0.4, 0.5, 0.6))))
                                .isEqualTo(1);

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId, organizationId, projectId, 2,
                                modelId, 3, contentHash,
                                new EmbeddingResult(List.of(0.7, 0.8, 0.9))))
                                .isEqualTo(1);

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId, organizationId, projectId, 1,
                                modelId, 3, contentHash,
                                new EmbeddingResult(List.of(0.1, 0.2, 0.3))))
                                .isZero();

                Map<String, Object> stored = jdbcTemplate.queryForMap(
                                """
                                                SELECT revision,
                                                       dimensions,
                                                       vector_dims(embedding) AS actual_dimensions,
                                                       embedding::text AS embedding_text
                                                FROM knowledge_embeddings
                                                WHERE learning_id = ?
                                                """,
                                learningId);

                assertThat(((Number) stored.get("revision")).intValue()).isEqualTo(2);
                assertThat(((Number) stored.get("dimensions")).intValue()).isEqualTo(3);
                assertThat(((Number) stored.get("actual_dimensions")).intValue()).isEqualTo(3);
                assertThat(stored.get("embedding_text").toString())
                                .contains("0.7", "0.8", "0.9");
        }

        @Test
        void shouldRejectEmbeddingWithIncorrectDimensions() {
                assertThatThrownBy(() -> knowledgeEmbeddingRepository.upsertIfNotOlder(
                                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                                1, "test:test-embedding-v1", 3, "a".repeat(64),
                                new EmbeddingResult(List.of(0.1, 0.2))))
                                .isInstanceOf(InvalidDataAccessApiUsageException.class)
                                .hasCauseInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("dimensions");
        }

        @Test
        void shouldRejectEmbeddingValuesThatOverflowFloatRange() {
                assertThatThrownBy(() -> knowledgeEmbeddingRepository.upsertIfNotOlder(
                                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                                1, "test:test-embedding-v1", 3, "a".repeat(64),
                                new EmbeddingResult(List.of(Double.MAX_VALUE, 0.2, 0.3))))
                                .isInstanceOf(InvalidDataAccessApiUsageException.class)
                                .hasCauseInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("supported vector range");
        }

        @Test
        void shouldBrowseIndexedLearningsThroughHttpEndpoint() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                ResponseEntity<Map> approvalResponse = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for HTTP retrieval test."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approvalResponse.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                UUID learningId = UUID.fromString(fixture.get("proposalId"));
                UUID organizationId = UUID.fromString(fixture.get("organizationId"));
                UUID projectId = UUID.fromString(fixture.get("projectId"));

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET indexing_status = 'INDEXED'
                                                WHERE id = ?
                                                """,
                                learningId);

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId,
                                organizationId,
                                projectId,
                                1,
                                "test:test-embedding-v1",
                                3,
                                "c".repeat(64),
                                new EmbeddingResult(List.of(0.1, 0.2, 0.3))))
                                .isEqualTo(1);

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalUrl(
                                                fixture.get("organizationId"),
                                                fixture.get("projectId"))
                                                .replace("/learning-proposals", "/learnings"),
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();

                Map<String, Object> body = response.getBody();

                assertThat(body.get("totalElements")).isEqualTo(1);

                List<Map<String, Object>> content = (List<Map<String, Object>>) body.get("content");

                assertThat(content).hasSize(1);
                assertThat(content.get(0).get("id").toString())
                                .isEqualTo(learningId.toString());
                assertThat(content.get(0).get("problem"))
                                .isEqualTo("Incorrect premium calculation");
        }

        @Test
        void shouldBrowseOnlyApprovedAndIndexedCurrentRevisionLearnings() {
                Map<String, String> approvedFixture = createDraftProposalFixture();

                submitDraftForReview(approvedFixture);

                ResponseEntity<Map> approvalResponse = restTemplate.exchange(
                                proposalDetailUrl(approvedFixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for knowledge indexing."),
                                                createIfMatchHeaders(approvedFixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approvalResponse.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                UUID approvedLearningId = UUID.fromString(approvedFixture.get("proposalId"));

                UUID approvedOrganizationId = UUID.fromString(approvedFixture.get("organizationId"));

                UUID approvedProjectId = UUID.fromString(approvedFixture.get("projectId"));

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET indexing_status = 'INDEXED'
                                                WHERE id = ?
                                                """,
                                approvedLearningId);

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                approvedLearningId,
                                approvedOrganizationId,
                                approvedProjectId,
                                1,
                                "test:test-embedding-v1",
                                3,
                                "a".repeat(64),
                                new EmbeddingResult(List.of(0.1, 0.2, 0.3))))
                                .isEqualTo(1);

                // A draft proposal with an embedding must remain invisible.
                Map<String, String> draftFixture = createDraftProposalFixture();

                UUID draftLearningId = UUID.fromString(draftFixture.get("proposalId"));

                UUID draftOrganizationId = UUID.fromString(draftFixture.get("organizationId"));

                UUID draftProjectId = UUID.fromString(draftFixture.get("projectId"));

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                draftLearningId,
                                draftOrganizationId,
                                draftProjectId,
                                1,
                                "test:test-embedding-v1",
                                3,
                                "b".repeat(64),
                                new EmbeddingResult(List.of(0.3, 0.2, 0.1))))
                                .isEqualTo(1);

                Page<KnowledgeSearchResult> results = knowledgeRetrievalRepository.browse(
                                approvedOrganizationId,
                                approvedProjectId,
                                null,
                                null,
                                PageRequest.of(0, 10));

                assertThat(results.getTotalElements()).isEqualTo(1);
                assertThat(results.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(approvedLearningId);
        }

        @Test
        void shouldFilterBrowseByComponentAndTag() {
                Map<String, String> fixture = createDraftProposalFixture();

                submitDraftForReview(fixture);

                ResponseEntity<Map> approvalResponse = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for retrieval."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approvalResponse.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                UUID learningId = UUID.fromString(fixture.get("proposalId"));
                UUID organizationId = UUID.fromString(fixture.get("organizationId"));
                UUID projectId = UUID.fromString(fixture.get("projectId"));

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET indexing_status = 'INDEXED'
                                                WHERE id = ?
                                                """,
                                learningId);

                knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId,
                                organizationId,
                                projectId,
                                1,
                                "test:test-embedding-v1",
                                3,
                                "c".repeat(64),
                                new EmbeddingResult(List.of(0.1, 0.2, 0.3)));

                Page<KnowledgeSearchResult> componentResults = knowledgeRetrievalRepository.browse(
                                organizationId,
                                projectId,
                                "PREMIUM",
                                null,
                                PageRequest.of(0, 10));

                assertThat(componentResults.getTotalElements()).isEqualTo(1);
                assertThat(componentResults.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(learningId);

                Page<KnowledgeSearchResult> tagResults = knowledgeRetrievalRepository.browse(
                                organizationId,
                                projectId,
                                null,
                                "calculation",
                                PageRequest.of(0, 10));

                assertThat(tagResults.getTotalElements()).isEqualTo(1);
                assertThat(tagResults.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(learningId);

                Page<KnowledgeSearchResult> missingTagResults = knowledgeRetrievalRepository.browse(
                                organizationId,
                                projectId,
                                null,
                                "database",
                                PageRequest.of(0, 10));

                assertThat(missingTagResults.getTotalElements()).isZero();
                assertThat(missingTagResults.getContent()).isEmpty();
        }

        @Test
        void shouldSearchUsingVectorAndFullTextRelevance() {
                Map<String, String> fixture = createDraftProposalFixture();

                submitDraftForReview(fixture);

                ResponseEntity<Map> approvalResponse = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for semantic retrieval."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approvalResponse.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                UUID learningId = UUID.fromString(fixture.get("proposalId"));
                UUID organizationId = UUID.fromString(fixture.get("organizationId"));
                UUID projectId = UUID.fromString(fixture.get("projectId"));

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET indexing_status = 'INDEXED'
                                                WHERE id = ?
                                                """,
                                learningId);

                knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId,
                                organizationId,
                                projectId,
                                1,
                                "test:test-embedding-v1",
                                3,
                                "d".repeat(64),
                                new EmbeddingResult(List.of(1.0, 0.0, 0.0)));

                Page<KnowledgeSearchResult> results = knowledgeRetrievalRepository.search(
                                organizationId,
                                projectId,
                                null,
                                null,
                                "test:test-embedding-v1",
                                3,
                                "premium calculation",
                                new float[] { 1.0f, 0.0f, 0.0f },
                                PageRequest.of(0, 10));

                assertThat(results.getTotalElements()).isEqualTo(1);
                assertThat(results.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(learningId);

                Page<KnowledgeSearchResult> wrongModelResults = knowledgeRetrievalRepository.search(
                                organizationId,
                                projectId,
                                null,
                                null,
                                "another-provider:another-model",
                                3,
                                "premium calculation",
                                new float[] { 1.0f, 0.0f, 0.0f },
                                PageRequest.of(0, 10));

                assertThat(wrongModelResults.getTotalElements()).isZero();
                assertThat(wrongModelResults.getContent()).isEmpty();
        }

        @Test
        void shouldSearchUsingLexicalFullTextWhenEmbeddingIsUnavailable() {
                Map<String, String> fixture = createDraftProposalFixture();

                approveAndIndexForRetrievalTest(fixture, "b".repeat(64));

                UUID learningId = UUID.fromString(fixture.get("proposalId"));
                UUID organizationId = UUID.fromString(fixture.get("organizationId"));
                UUID projectId = UUID.fromString(fixture.get("projectId"));

                // Matching query should return the approved and indexed learning.
                Page<KnowledgeSearchResult> matchingResults =
                                knowledgeRetrievalRepository.lexicalSearch(
                                                organizationId,
                                                projectId,
                                                null,
                                                null,
                                                "premium calculation",
                                                PageRequest.of(0, 10));

                assertThat(matchingResults.getTotalElements()).isEqualTo(1);
                assertThat(matchingResults.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(learningId);

                assertThat(matchingResults.getContent().get(0).problem())
                                .isEqualTo("Incorrect premium calculation");
                assertThat(matchingResults.getContent().get(0).indexedAt())
                                .isNotNull();

                // An unrelated query should return no results.
                Page<KnowledgeSearchResult> unmatchedResults =
                                knowledgeRetrievalRepository.lexicalSearch(
                                                organizationId,
                                                projectId,
                                                null,
                                                null,
                                                "nonexistenttoken",
                                                PageRequest.of(0, 10));

                assertThat(unmatchedResults.getTotalElements()).isZero();
                assertThat(unmatchedResults.getContent()).isEmpty();

                // Component filtering should be applied to lexical results.
                Page<KnowledgeSearchResult> componentResults =
                                knowledgeRetrievalRepository.lexicalSearch(
                                                organizationId,
                                                projectId,
                                                "PREMIUM",
                                                null,
                                                "premium calculation",
                                                PageRequest.of(0, 10));

                assertThat(componentResults.getTotalElements()).isEqualTo(1);
                assertThat(componentResults.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(learningId);

                Page<KnowledgeSearchResult> wrongComponentResults =
                                knowledgeRetrievalRepository.lexicalSearch(
                                                organizationId,
                                                projectId,
                                                "CLAIMS",
                                                null,
                                                "premium calculation",
                                                PageRequest.of(0, 10));

                assertThat(wrongComponentResults.getTotalElements()).isZero();

                // Tag filtering should be applied to lexical results.
                Page<KnowledgeSearchResult> tagResults =
                                knowledgeRetrievalRepository.lexicalSearch(
                                                organizationId,
                                                projectId,
                                                null,
                                                "calculation",
                                                "premium calculation",
                                                PageRequest.of(0, 10));

                assertThat(tagResults.getTotalElements()).isEqualTo(1);
                assertThat(tagResults.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(learningId);

                Page<KnowledgeSearchResult> wrongTagResults =
                                knowledgeRetrievalRepository.lexicalSearch(
                                                organizationId,
                                                projectId,
                                                null,
                                                "database",
                                                "premium calculation",
                                                PageRequest.of(0, 10));

                assertThat(wrongTagResults.getTotalElements()).isZero();

                // A different project must not see this project's indexed learning.
                Page<KnowledgeSearchResult> wrongProjectResults =
                                knowledgeRetrievalRepository.lexicalSearch(
                                                organizationId,
                                                UUID.randomUUID(),
                                                null,
                                                null,
                                                "premium calculation",
                                                PageRequest.of(0, 10));

                assertThat(wrongProjectResults.getTotalElements()).isZero();
                assertThat(wrongProjectResults.getContent()).isEmpty();

                // A different organization must not see this organization's learning.
                Page<KnowledgeSearchResult> wrongOrganizationResults =
                                knowledgeRetrievalRepository.lexicalSearch(
                                                UUID.randomUUID(),
                                                projectId,
                                                null,
                                                null,
                                                "premium calculation",
                                                PageRequest.of(0, 10));

                assertThat(wrongOrganizationResults.getTotalElements()).isZero();
                assertThat(wrongOrganizationResults.getContent()).isEmpty();
        }

        @Test
        void shouldForbidOrganizationMemberWithoutProjectMembershipFromBrowsingLearnings() {
                Map<String, String> fixture = createDraftProposalFixture();

                Map<String, String> organizationOnlyMember = registerAndLogin();

                addOrganizationMembership(
                                fixture.get("organizationId"),
                                organizationOnlyMember);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations/" + fixture.get("organizationId")
                                                + "/projects/" + fixture.get("projectId")
                                                + "/learnings",
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(
                                                                organizationOnlyMember.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldAllowProjectViewerToBrowseLearnings() {
                Map<String, String> fixture = createDraftProposalFixture();

                Map<String, String> viewer = registerAndLogin();

                addOrganizationMembership(fixture.get("organizationId"), viewer);
                addProjectMembership(
                                fixture.get("projectId"),
                                viewer,
                                "PROJECT_VIEWER",
                                false);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations/" + fixture.get("organizationId")
                                                + "/projects/" + fixture.get("projectId")
                                                + "/learnings",
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(viewer.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("totalElements")).isEqualTo(0);
        }

        @Test
        void shouldRejectUnauthenticatedKnowledgeBrowseRequest() {
                Map<String, String> fixture = createDraftProposalFixture();

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations/" + fixture.get("organizationId")
                                                + "/projects/" + fixture.get("projectId")
                                                + "/learnings",
                                HttpMethod.GET,
                                HttpEntity.EMPTY,
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        void shouldFilterLearningsByComponentAndTagThroughHttpEndpoint() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                ResponseEntity<Map> approvalResponse = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for filter test."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approvalResponse.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                UUID learningId = UUID.fromString(fixture.get("proposalId"));

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET indexing_status = 'INDEXED'
                                                WHERE id = ?
                                                """,
                                learningId);

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId,
                                UUID.fromString(fixture.get("organizationId")),
                                UUID.fromString(fixture.get("projectId")),
                                1,
                                "test:test-embedding-v1",
                                3,
                                "d".repeat(64),
                                new EmbeddingResult(List.of(0.1, 0.2, 0.3))))
                                .isEqualTo(1);

                String baseUrl = "/api/v1/organizations/"
                                + fixture.get("organizationId")
                                + "/projects/" + fixture.get("projectId")
                                + "/learnings";

                HttpEntity<Void> request = new HttpEntity<>(
                                createAuthHeaders(fixture.get("ownerToken")));

                ResponseEntity<Map> componentResponse = restTemplate.exchange(
                                baseUrl + "?component=PREMIUM",
                                HttpMethod.GET,
                                request,
                                Map.class);

                assertThat(componentResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(componentResponse.getBody()).isNotNull();
                assertThat(componentResponse.getBody().get("totalElements")).isEqualTo(1);

                ResponseEntity<Map> tagResponse = restTemplate.exchange(
                                baseUrl + "?tag=calculation",
                                HttpMethod.GET,
                                request,
                                Map.class);

                assertThat(tagResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(tagResponse.getBody()).isNotNull();
                assertThat(tagResponse.getBody().get("totalElements")).isEqualTo(1);

                ResponseEntity<Map> unmatchedTagResponse = restTemplate.exchange(
                                baseUrl + "?tag=database",
                                HttpMethod.GET,
                                request,
                                Map.class);

                assertThat(unmatchedTagResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(unmatchedTagResponse.getBody()).isNotNull();
                assertThat(unmatchedTagResponse.getBody().get("totalElements")).isEqualTo(0);
        }

        @Test
        void shouldApplyPaginationToKnowledgeBrowseThroughHttpEndpoint() {
                Map<String, String> firstFixture = createDraftProposalFixture();
                Map<String, String> secondFixture = createDraftProposalFixture(
                                firstFixture.get("organizationId"),
                                firstFixture.get("projectId"),
                                firstFixture.get("ownerToken"),
                                firstFixture.get("reviewerToken"),
                                firstFixture.get("reviewerId"));

                approveAndIndexForRetrievalTest(firstFixture, "e".repeat(64));
                approveAndIndexForRetrievalTest(secondFixture, "f".repeat(64));

                System.out.println("First proposal: " + jdbcTemplate.queryForMap(
                                """
                                                SELECT lifecycle_status, indexing_status, revision,
                                                       approved_revision, revoked_at,
                                                       superseded_by_learning_id
                                                FROM learning_proposals
                                                WHERE id = ?
                                                """,
                                UUID.fromString(firstFixture.get("proposalId"))));

                System.out.println("Second proposal: " + jdbcTemplate.queryForMap(
                                """
                                                SELECT lifecycle_status, indexing_status, revision,
                                                       approved_revision, revoked_at,
                                                       superseded_by_learning_id
                                                FROM learning_proposals
                                                WHERE id = ?
                                                """,
                                UUID.fromString(secondFixture.get("proposalId"))));

                System.out.println("Embedding rows: " + jdbcTemplate.queryForList(
                                """
                                                SELECT learning_id, revision, organization_id, project_id
                                                FROM knowledge_embeddings
                                                WHERE learning_id IN (?, ?)
                                                """,
                                UUID.fromString(firstFixture.get("proposalId")),
                                UUID.fromString(secondFixture.get("proposalId"))));

                String baseUrl = "/api/v1/organizations/"
                                + firstFixture.get("organizationId")
                                + "/projects/" + firstFixture.get("projectId")
                                + "/learnings";

                ResponseEntity<Map> response = restTemplate.exchange(
                                baseUrl + "?page=0&size=1",
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(firstFixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("totalElements")).isEqualTo(2);
                assertThat(response.getBody().get("totalPages")).isEqualTo(2);
                assertThat(response.getBody().get("size")).isEqualTo(1);
                assertThat(response.getBody().get("number")).isEqualTo(0);

                List<Map<String, Object>> content = (List<Map<String, Object>>) response.getBody().get("content");

                assertThat(content).hasSize(1);
        }

        @Test
        void shouldExposeBrowseEndpointForAuthorizedProjectMember() {
                Map<String, String> fixture = createDraftProposalFixture();

                String learningsUrl = "/api/v1/organizations/"
                                + fixture.get("organizationId")
                                + "/projects/"
                                + fixture.get("projectId")
                                + "/learnings";

                ResponseEntity<Map> response = restTemplate.exchange(
                                learningsUrl,
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("totalElements")).isEqualTo(0);
                assertThat((List<?>) response.getBody().get("content")).isEmpty();
        }

        @Test
        void shouldRejectOrganizationMemberWithoutProjectMembershipFromBrowsingLearnings() {
                Map<String, String> fixture = createDraftProposalFixture();

                Map<String, String> organizationOnlyUser = registerAndLogin();
                addOrganizationMembership(
                                fixture.get("organizationId"),
                                organizationOnlyUser);

                String learningsUrl = "/api/v1/organizations/"
                                + fixture.get("organizationId")
                                + "/projects/"
                                + fixture.get("projectId")
                                + "/learnings";

                ResponseEntity<Map> response = restTemplate.exchange(
                                learningsUrl,
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(organizationOnlyUser.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldExposeSemanticSearchEndpointForAuthorizedProjectMember() {
                when(embeddingPort.providerName()).thenReturn("test");
                when(embeddingPort.modelName()).thenReturn("test-embedding-v1");
                when(embeddingPort.embed(anyString()))
                                .thenReturn(new EmbeddingResult(List.of(0.1, 0.2, 0.3)));

                Map<String, String> fixture = createDraftProposalFixture();

                String learningsUrl = "/api/v1/organizations/"
                                + fixture.get("organizationId")
                                + "/projects/"
                                + fixture.get("projectId")
                                + "/learnings?q=premium%20calculation";

                ResponseEntity<Map> response = restTemplate.exchange(
                                learningsUrl,
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("totalElements")).isEqualTo(0);
                assertThat((List<?>) response.getBody().get("content")).isEmpty();
        }

        @Test
        void shouldRejectOrganizationMemberWithoutProjectMembershipFromSemanticSearch() {
                Map<String, String> fixture = createDraftProposalFixture();

                Map<String, String> organizationOnlyUser = registerAndLogin();
                addOrganizationMembership(
                                fixture.get("organizationId"),
                                organizationOnlyUser);

                String learningsUrl = "/api/v1/organizations/"
                                + fixture.get("organizationId")
                                + "/projects/"
                                + fixture.get("projectId")
                                + "/learnings?q=premium%20calculation";

                ResponseEntity<Map> response = restTemplate.exchange(
                                learningsUrl,
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(organizationOnlyUser.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldRejectBrowseRequestWithPageSizeAboveMaximum() {
                Map<String, String> fixture = createDraftProposalFixture();

                String learningsUrl = "/api/v1/organizations/"
                                + fixture.get("organizationId")
                                + "/projects/"
                                + fixture.get("projectId")
                                + "/learnings?size=51";

                ResponseEntity<Map> response = restTemplate.exchange(
                                learningsUrl,
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.BAD_REQUEST);
        }

        @Test
        void shouldFindApprovedAndIndexedLearningById() {
                Map<String, String> fixture = createDraftProposalFixture();

                submitDraftForReview(fixture);

                ResponseEntity<Map> approvalResponse = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for knowledge indexing."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approvalResponse.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                UUID learningId = UUID.fromString(fixture.get("proposalId"));
                UUID organizationId = UUID.fromString(fixture.get("organizationId"));
                UUID projectId = UUID.fromString(fixture.get("projectId"));

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET indexing_status = 'INDEXED'
                                                WHERE id = ?
                                                """,
                                learningId);

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId,
                                organizationId,
                                projectId,
                                1,
                                "test:test-embedding-v1",
                                3,
                                "c".repeat(64),
                                new EmbeddingResult(List.of(0.1, 0.2, 0.3))))
                                .isEqualTo(1);

                Optional<KnowledgeSearchResult> result = knowledgeRetrievalRepository.findById(
                                organizationId,
                                projectId,
                                learningId);

                assertThat(result).isPresent();
                assertThat(result.get().id()).isEqualTo(learningId);
                assertThat(result.get().problem())
                                .isEqualTo("Incorrect premium calculation");
                assertThat(result.get().indexedAt()).isNotNull();
        }

        @Test
        void shouldNotFindDraftLearningByIdEvenWhenEmbeddingExists() {
                Map<String, String> fixture = createDraftProposalFixture();

                UUID learningId = UUID.fromString(fixture.get("proposalId"));
                UUID organizationId = UUID.fromString(fixture.get("organizationId"));
                UUID projectId = UUID.fromString(fixture.get("projectId"));

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId,
                                organizationId,
                                projectId,
                                1,
                                "test:test-embedding-v1",
                                3,
                                "d".repeat(64),
                                new EmbeddingResult(List.of(0.3, 0.2, 0.1))))
                                .isEqualTo(1);

                Optional<KnowledgeSearchResult> result = knowledgeRetrievalRepository.findById(
                                organizationId,
                                projectId,
                                learningId);

                assertThat(result).isEmpty();
        }

        @Test
        void shouldExposeLearningDetailEndpointForAuthorizedProjectMember() {
                Map<String, String> fixture = createDraftProposalFixture();

                submitDraftForReview(fixture);

                ResponseEntity<Map> approvalResponse = restTemplate.exchange(
                                proposalDetailUrl(fixture) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved for knowledge indexing."),
                                                createIfMatchHeaders(fixture.get("reviewerToken"), 1L)),
                                Map.class);

                assertThat(approvalResponse.getStatusCode())
                                .isEqualTo(HttpStatus.ACCEPTED);

                UUID learningId = UUID.fromString(fixture.get("proposalId"));
                UUID organizationId = UUID.fromString(fixture.get("organizationId"));
                UUID projectId = UUID.fromString(fixture.get("projectId"));

                jdbcTemplate.update(
                                """
                                                UPDATE learning_proposals
                                                SET indexing_status = 'INDEXED'
                                                WHERE id = ?
                                                """,
                                learningId);

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId,
                                organizationId,
                                projectId,
                                1,
                                "test:test-embedding-v1",
                                3,
                                "c".repeat(64),
                                new EmbeddingResult(List.of(0.1, 0.2, 0.3))))
                                .isEqualTo(1);

                String learningUrl = "/api/v1/organizations/"
                                + organizationId
                                + "/projects/"
                                + projectId
                                + "/learnings/"
                                + learningId;

                ResponseEntity<Map> response = restTemplate.exchange(
                                learningUrl,
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("id").toString())
                                .isEqualTo(learningId.toString());
                assertThat(response.getBody().get("problem"))
                                .isEqualTo("Incorrect premium calculation");
        }

        @Test
        void shouldNotExposeDraftLearningThroughDetailEndpoint() {
                Map<String, String> fixture = createDraftProposalFixture();

                UUID learningId = UUID.fromString(fixture.get("proposalId"));
                UUID organizationId = UUID.fromString(fixture.get("organizationId"));
                UUID projectId = UUID.fromString(fixture.get("projectId"));

                assertThat(knowledgeEmbeddingRepository.upsertIfNotOlder(
                                learningId,
                                organizationId,
                                projectId,
                                1,
                                "test:test-embedding-v1",
                                3,
                                "d".repeat(64),
                                new EmbeddingResult(List.of(0.3, 0.2, 0.1))))
                                .isEqualTo(1);

                String learningUrl = "/api/v1/organizations/"
                                + organizationId
                                + "/projects/"
                                + projectId
                                + "/learnings/"
                                + learningId;

                ResponseEntity<Map> response = restTemplate.exchange(
                                learningUrl,
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        @Test
        void shouldRejectOrganizationMemberWithoutProjectMembershipFromGettingLearningDetail() {
                Map<String, String> fixture = createDraftProposalFixture();

                Map<String, String> organizationOnlyUser = registerAndLogin();

                addOrganizationMembership(
                                fixture.get("organizationId"),
                                organizationOnlyUser);

                String learningUrl = "/api/v1/organizations/"
                                + fixture.get("organizationId")
                                + "/projects/"
                                + fixture.get("projectId")
                                + "/learnings/"
                                + fixture.get("proposalId");

                ResponseEntity<Map> response = restTemplate.exchange(
                                learningUrl,
                                HttpMethod.GET,
                                new HttpEntity<>(
                                                createAuthHeaders(organizationOnlyUser.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldAllowAuthorizedProjectMemberToListAndFetchProposalWithETag() {
                Map<String, String> fixture = createDraftProposalFixture();

                ResponseEntity<Map> draftDetail = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(fixture.get("ownerToken"))),
                                Map.class);

                assertThat(draftDetail.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(draftDetail.getHeaders().getETag()).isEqualTo("\"0\"");
                assertThat(draftDetail.getBody()).isNotNull();
                assertThat(draftDetail.getBody().get("lifecycleStatus")).isEqualTo("DRAFT");
                assertThat(draftDetail.getBody().get("version")).isEqualTo(0);

                submitDraftForReview(fixture);

                ResponseEntity<Map> pendingDetail = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(fixture.get("reviewerToken"))),
                                Map.class);

                assertThat(pendingDetail.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(pendingDetail.getHeaders().getETag()).isEqualTo("\"1\"");
                assertThat(pendingDetail.getBody()).isNotNull();
                assertThat(pendingDetail.getBody().get("lifecycleStatus"))
                                .isEqualTo("PENDING_REVIEW");

                ResponseEntity<Map> proposalList = restTemplate.exchange(
                                proposalUrl(
                                                fixture.get("organizationId"),
                                                fixture.get("projectId")),
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(fixture.get("reviewerToken"))),
                                Map.class);

                assertThat(proposalList.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(proposalList.getBody()).isNotNull();
                assertThat(proposalList.getBody().get("totalElements")).isEqualTo(1);
                List<Map> listedProposals = (List<Map>) proposalList.getBody().get("content");
                assertThat(listedProposals).hasSize(1);
                assertThat(listedProposals.get(0).get("id").toString())
                                .isEqualTo(fixture.get("proposalId"));

                Map<String, String> orgOnlyUser = registerAndLogin();
                addOrganizationMembership(fixture.get("organizationId"), orgOnlyUser);

                ResponseEntity<Map> forbiddenDetail = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(orgOnlyUser.get("accessToken"))),
                                Map.class);

                assertThat(forbiddenDetail.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldRejectSingleQuoteIfMatchHeaderWithBadRequest() {
                Map<String, String> fixture = createDraftProposalFixture();

                HttpHeaders headers = createAuthHeaders(fixture.get("ownerToken"));
                headers.set("If-Match", "\"");

                ResponseEntity<Map> response = restTemplate.exchange(
                                proposalDetailUrl(fixture),
                                HttpMethod.PATCH,
                                new HttpEntity<>(validUpdateRequest(), headers),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }

        @Test
        void shouldRejectStaleIfMatchVersionOnAllReviewDecisions() {
                Map<String, String> fixture = createDraftProposalFixture();
                submitDraftForReview(fixture);

                for (String action : List.of("/request-changes", "/reject", "/approve")) {
                        ResponseEntity<Map> response = restTemplate.exchange(
                                        proposalDetailUrl(fixture) + action,
                                        HttpMethod.POST,
                                        new HttpEntity<>(
                                                        Map.of("comments", "Review against stale version."),
                                                        createIfMatchHeaders(fixture.get("reviewerToken"), 99L)),
                                        Map.class);

                        assertThat(response.getStatusCode())
                                        .isEqualTo(HttpStatus.PRECONDITION_FAILED);
                }

                String lifecycleStatus = jdbcTemplate.queryForObject(
                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                String.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(lifecycleStatus).isEqualTo("PENDING_REVIEW");

                Integer reviewCount = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ?",
                                Integer.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(reviewCount).isZero();

                Integer outboxCount = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = ?",
                                Integer.class,
                                UUID.fromString(fixture.get("proposalId")));

                assertThat(outboxCount).isZero();
        }

        @Test
        void shouldSupersedeApprovedLearningAndExcludeItFromRetrieval() {
                Map<String, String> oldFixture = createDraftProposalFixture();
                Map<String, String> newFixture = createDraftProposalFixture(
                                oldFixture.get("organizationId"),
                                oldFixture.get("projectId"),
                                oldFixture.get("ownerToken"),
                                oldFixture.get("reviewerToken"),
                                oldFixture.get("reviewerId"));

                approveAndIndexForRetrievalTest(oldFixture, "a".repeat(64));
                approveAndIndexForRetrievalTest(newFixture, "b".repeat(64));

                UUID organizationId = UUID.fromString(oldFixture.get("organizationId"));
                UUID projectId = UUID.fromString(oldFixture.get("projectId"));
                UUID oldId = UUID.fromString(oldFixture.get("proposalId"));
                UUID newId = UUID.fromString(newFixture.get("proposalId"));

                Map<String, Object> oldBefore = jdbcTemplate.queryForMap(
                                """
                                                SELECT approved_by, approved_revision, approved_at,
                                                       indexing_status, revision, version
                                                FROM learning_proposals
                                                WHERE id = ?
                                                """,
                                oldId);

                long oldVersion = ((Number) oldBefore.get("version")).longValue();

                ResponseEntity<Map> supersedeResponse = restTemplate.exchange(
                                proposalDetailUrl(oldFixture) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", newId.toString(),
                                                                "comments", "  Replaced with updated guidance.  "),
                                                createIfMatchHeaders(oldFixture.get("reviewerToken"), oldVersion)),
                                Map.class);

                assertThat(supersedeResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(supersedeResponse.getHeaders().getETag())
                                .isEqualTo("\"" + (oldVersion + 1) + "\"");
                assertThat(supersedeResponse.getBody()).isNotNull();
                assertThat(supersedeResponse.getBody().get("lifecycleStatus")).isEqualTo("SUPERSEDED");
                assertThat(supersedeResponse.getBody().get("supersededByLearningId"))
                                .isEqualTo(newId.toString());
                assertThat(supersedeResponse.getBody().get("supersedesLearningId")).isNull();

                ResponseEntity<Map> replacementDetail = restTemplate.exchange(
                                proposalDetailUrl(newFixture),
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(oldFixture.get("reviewerToken"))),
                                Map.class);

                assertThat(replacementDetail.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(replacementDetail.getBody()).isNotNull();
                assertThat(replacementDetail.getBody().get("lifecycleStatus")).isEqualTo("APPROVED");
                assertThat(replacementDetail.getBody().get("supersedesLearningId"))
                                .isEqualTo(oldId.toString());
                assertThat(replacementDetail.getBody().get("supersededByLearningId")).isNull();

                // Audit metadata and indexing state on the superseded learning remain preserved.
                Map<String, Object> oldAfter = jdbcTemplate.queryForMap(
                                """
                                                SELECT approved_by, approved_revision, approved_at,
                                                       indexing_status, revision
                                                FROM learning_proposals
                                                WHERE id = ?
                                                """,
                                oldId);

                assertThat(oldAfter.get("approved_by")).isEqualTo(oldBefore.get("approved_by"));
                assertThat(oldAfter.get("approved_revision")).isEqualTo(oldBefore.get("approved_revision"));
                assertThat(oldAfter.get("approved_at")).isEqualTo(oldBefore.get("approved_at"));
                assertThat(oldAfter.get("indexing_status")).isEqualTo("INDEXED");
                assertThat(oldAfter.get("revision")).isEqualTo(oldBefore.get("revision"));

                Map<String, Object> supersedeReview = jdbcTemplate.queryForMap(
                                """
                                                SELECT action, comments, proposal_revision
                                                FROM learning_reviews
                                                WHERE learning_id = ? AND action = 'SUPERSEDED'
                                                """,
                                oldId);

                assertThat(supersedeReview.get("comments"))
                                .isEqualTo("Replaced with updated guidance.");
                assertThat(supersedeReview.get("proposal_revision"))
                                .isEqualTo(oldBefore.get("revision"));

                // Retrieval excludes superseded guidance immediately across all paths.
                Page<KnowledgeSearchResult> browsed = knowledgeRetrievalRepository.browse(
                                organizationId, projectId, null, null, PageRequest.of(0, 10));
                assertThat(browsed.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(newId);

                Page<KnowledgeSearchResult> lexical = knowledgeRetrievalRepository.lexicalSearch(
                                organizationId, projectId, null, null, "premium calculation", PageRequest.of(0, 10));
                assertThat(lexical.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(newId);

                Page<KnowledgeSearchResult> hybrid = knowledgeRetrievalRepository.search(
                                organizationId,
                                projectId,
                                null,
                                null,
                                "test:test-embedding-v1",
                                3,
                                "premium calculation",
                                new float[] { 0.1f, 0.2f, 0.3f },
                                PageRequest.of(0, 10));
                assertThat(hybrid.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(newId);

                assertThat(knowledgeRetrievalRepository.findById(organizationId, projectId, oldId))
                                .isEmpty();
                assertThat(knowledgeRetrievalRepository.findById(organizationId, projectId, newId))
                                .isPresent();
        }

        @Test
        void shouldAllowLinearSupersessionChainAndRejectCycle() {
                Map<String, String> fixtureA = createDraftProposalFixture();
                Map<String, String> fixtureB = createDraftProposalFixture(
                                fixtureA.get("organizationId"),
                                fixtureA.get("projectId"),
                                fixtureA.get("ownerToken"),
                                fixtureA.get("reviewerToken"),
                                fixtureA.get("reviewerId"));
                Map<String, String> fixtureC = createDraftProposalFixture(
                                fixtureA.get("organizationId"),
                                fixtureA.get("projectId"),
                                fixtureA.get("ownerToken"),
                                fixtureA.get("reviewerToken"),
                                fixtureA.get("reviewerId"));

                approveAndIndexForRetrievalTest(fixtureA, "1".repeat(64));
                approveAndIndexForRetrievalTest(fixtureB, "2".repeat(64));
                approveAndIndexForRetrievalTest(fixtureC, "3".repeat(64));

                UUID orgId = UUID.fromString(fixtureA.get("organizationId"));
                UUID projectId = UUID.fromString(fixtureA.get("projectId"));
                UUID idA = UUID.fromString(fixtureA.get("proposalId"));
                UUID idB = UUID.fromString(fixtureB.get("proposalId"));
                UUID idC = UUID.fromString(fixtureC.get("proposalId"));

                // Self-supersession rejected.
                ResponseEntity<Map> selfSupersede = restTemplate.exchange(
                                proposalDetailUrl(fixtureA) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", idA.toString(),
                                                                "comments", "Self supersede attempt."),
                                                createIfMatchHeaders(fixtureA.get("reviewerToken"), 2L)),
                                Map.class);
                assertThat(selfSupersede.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

                // A -> B succeeds.
                ResponseEntity<Map> aToB = restTemplate.exchange(
                                proposalDetailUrl(fixtureA) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", idB.toString(),
                                                                "comments", "Superseded A with B."),
                                                createIfMatchHeaders(fixtureA.get("reviewerToken"), 2L)),
                                Map.class);
                assertThat(aToB.getStatusCode()).isEqualTo(HttpStatus.OK);

                // B -> A (cycle) rejected.
                Long versionBAfter = jdbcTemplate.queryForObject(
                                "SELECT version FROM learning_proposals WHERE id = ?", Long.class, idB);
                ResponseEntity<Map> bToA = restTemplate.exchange(
                                proposalDetailUrl(fixtureB) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", idA.toString(),
                                                                "comments", "Cycle attempt."),
                                                createIfMatchHeaders(fixtureA.get("reviewerToken"), versionBAfter)),
                                Map.class);
                assertThat(bToA.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

                // B -> C succeeds (linear chain A -> B -> C).
                ResponseEntity<Map> bToC = restTemplate.exchange(
                                proposalDetailUrl(fixtureB) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", idC.toString(),
                                                                "comments", "Superseded B with C."),
                                                createIfMatchHeaders(fixtureA.get("reviewerToken"), versionBAfter)),
                                Map.class);
                assertThat(bToC.getStatusCode()).isEqualTo(HttpStatus.OK);

                assertThat(jdbcTemplate.queryForObject(
                                "SELECT superseded_by_learning_id FROM learning_proposals WHERE id = ?",
                                UUID.class, idA)).isEqualTo(idB);
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT supersedes_learning_id FROM learning_proposals WHERE id = ?",
                                UUID.class, idB)).isEqualTo(idA);
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT superseded_by_learning_id FROM learning_proposals WHERE id = ?",
                                UUID.class, idB)).isEqualTo(idC);
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT supersedes_learning_id FROM learning_proposals WHERE id = ?",
                                UUID.class, idC)).isEqualTo(idB);

                Page<KnowledgeSearchResult> browsed = knowledgeRetrievalRepository.browse(
                                orgId, projectId, null, null, PageRequest.of(0, 10));
                assertThat(browsed.getContent())
                                .extracting(KnowledgeSearchResult::id)
                                .containsExactly(idC);
        }

        @Test
        void shouldRejectInvalidReplacementStatesAndCrossProjectOrUnauthorizedSupersede() {
                Map<String, String> oldFixture = createDraftProposalFixture();
                String orgId = oldFixture.get("organizationId");
                String projectId = oldFixture.get("projectId");
                String ownerToken = oldFixture.get("ownerToken");
                String reviewerToken = oldFixture.get("reviewerToken");
                String reviewerId = oldFixture.get("reviewerId");

                approveAndIndexForRetrievalTest(oldFixture, "a".repeat(64));
                UUID oldId = UUID.fromString(oldFixture.get("proposalId"));

                // Non-indexed approved replacement -> 409.
                Map<String, String> pendingReplacement = createDraftProposalFixture(
                                orgId, projectId, ownerToken, reviewerToken, reviewerId);
                submitDraftForReview(pendingReplacement);
                ResponseEntity<Map> approvePending = restTemplate.exchange(
                                proposalDetailUrl(pendingReplacement) + "/approve",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of("comments", "Approved without indexing."),
                                                createIfMatchHeaders(reviewerToken, 1L)),
                                Map.class);
                assertThat(approvePending.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

                ResponseEntity<Map> pendingResponse = restTemplate.exchange(
                                proposalDetailUrl(oldFixture) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", pendingReplacement.get("proposalId"),
                                                                "comments", "Replacement is not indexed yet."),
                                                createIfMatchHeaders(reviewerToken, 2L)),
                                Map.class);
                assertThat(pendingResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

                // Marked INDEXED but missing embedding row -> 409.
                jdbcTemplate.update(
                                "UPDATE learning_proposals SET indexing_status = 'INDEXED' WHERE id = ?",
                                UUID.fromString(pendingReplacement.get("proposalId")));
                ResponseEntity<Map> missingEmbeddingResponse = restTemplate.exchange(
                                proposalDetailUrl(oldFixture) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", pendingReplacement.get("proposalId"),
                                                                "comments", "Missing embedding row."),
                                                createIfMatchHeaders(reviewerToken, 2L)),
                                Map.class);
                assertThat(missingEmbeddingResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

                // Embedding exists but revision does not match approved_revision -> 409.
                Map<String, String> staleEmbeddingReplacement = createDraftProposalFixture(
                                orgId, projectId, ownerToken, reviewerToken, reviewerId);
                approveAndIndexForRetrievalTest(staleEmbeddingReplacement, "e".repeat(64));
                jdbcTemplate.update(
                                "UPDATE knowledge_embeddings SET revision = 2 WHERE learning_id = ?",
                                UUID.fromString(staleEmbeddingReplacement.get("proposalId")));

                ResponseEntity<Map> staleEmbeddingResponse = restTemplate.exchange(
                                proposalDetailUrl(oldFixture) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", staleEmbeddingReplacement.get("proposalId"),
                                                                "comments", "Stale embedding revision."),
                                                createIfMatchHeaders(reviewerToken, 2L)),
                                Map.class);
                assertThat(staleEmbeddingResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

                // Cross-project replacement -> 404.
                Map<String, String> otherProjectFixture = createDraftProposalFixture();
                approveAndIndexForRetrievalTest(otherProjectFixture, "f".repeat(64));
                ResponseEntity<Map> crossProjectResponse = restTemplate.exchange(
                                proposalDetailUrl(oldFixture) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", otherProjectFixture.get("proposalId"),
                                                                "comments", "Cross-project replacement."),
                                                createIfMatchHeaders(reviewerToken, 2L)),
                                Map.class);
                assertThat(crossProjectResponse.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

                // PROJECT_VIEWER without canReview -> 403.
                Map<String, String> viewer = registerAndLogin();
                addOrganizationMembership(orgId, viewer);
                addProjectMembership(projectId, viewer, "PROJECT_VIEWER", false);
                ResponseEntity<Map> viewerResponse = restTemplate.exchange(
                                proposalDetailUrl(oldFixture) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", staleEmbeddingReplacement.get("proposalId"),
                                                                "comments", "Viewer attempt."),
                                                createIfMatchHeaders(viewer.get("accessToken"), 2L)),
                                Map.class);
                assertThat(viewerResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

                // Stale If-Match version -> 412.
                ResponseEntity<Map> staleVersionResponse = restTemplate.exchange(
                                proposalDetailUrl(oldFixture) + "/supersede",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "replacementLearningId", staleEmbeddingReplacement.get("proposalId"),
                                                                "comments", "Stale version attempt."),
                                                createIfMatchHeaders(reviewerToken, 99L)),
                                Map.class);
                assertThat(staleVersionResponse.getStatusCode()).isEqualTo(HttpStatus.PRECONDITION_FAILED);

                // Original learning remains untouched with zero SUPERSEDED reviews.
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                String.class, oldId)).isEqualTo("APPROVED");
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT superseded_by_learning_id FROM learning_proposals WHERE id = ?",
                                UUID.class, oldId)).isNull();
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ? AND action = 'SUPERSEDED'",
                                Integer.class, oldId)).isZero();
        }

        @Test
        void shouldSerializeConcurrentSupersedeRequestsWithoutPartialState() throws Exception {
                Map<String, String> oldFixture = createDraftProposalFixture();
                Map<String, String> replB = createDraftProposalFixture(
                                oldFixture.get("organizationId"),
                                oldFixture.get("projectId"),
                                oldFixture.get("ownerToken"),
                                oldFixture.get("reviewerToken"),
                                oldFixture.get("reviewerId"));
                Map<String, String> replC = createDraftProposalFixture(
                                oldFixture.get("organizationId"),
                                oldFixture.get("projectId"),
                                oldFixture.get("ownerToken"),
                                oldFixture.get("reviewerToken"),
                                oldFixture.get("reviewerId"));

                approveAndIndexForRetrievalTest(oldFixture, "a".repeat(64));
                approveAndIndexForRetrievalTest(replB, "b".repeat(64));
                approveAndIndexForRetrievalTest(replC, "c".repeat(64));

                UUID oldId = UUID.fromString(oldFixture.get("proposalId"));
                UUID idB = UUID.fromString(replB.get("proposalId"));
                UUID idC = UUID.fromString(replC.get("proposalId"));
                long oldVersion = jdbcTemplate.queryForObject(
                                "SELECT version FROM learning_proposals WHERE id = ?", Long.class, oldId);

                ExecutorService executor = Executors.newFixedThreadPool(2);
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);

                try {
                        Future<HttpStatus> callB = executor.submit(() -> {
                                ready.countDown();
                                if (!start.await(10, TimeUnit.SECONDS)) {
                                        throw new IllegalStateException("Timed out waiting to start.");
                                }
                                ResponseEntity<Map> res = restTemplate.exchange(
                                                proposalDetailUrl(oldFixture) + "/supersede",
                                                HttpMethod.POST,
                                                new HttpEntity<>(
                                                                Map.of(
                                                                                "replacementLearningId", idB.toString(),
                                                                                "comments", "Concurrent supersede with B."),
                                                                createIfMatchHeaders(oldFixture.get("reviewerToken"), oldVersion)),
                                                Map.class);
                                return HttpStatus.valueOf(res.getStatusCode().value());
                        });

                        Future<HttpStatus> callC = executor.submit(() -> {
                                ready.countDown();
                                if (!start.await(10, TimeUnit.SECONDS)) {
                                        throw new IllegalStateException("Timed out waiting to start.");
                                }
                                ResponseEntity<Map> res = restTemplate.exchange(
                                                proposalDetailUrl(oldFixture) + "/supersede",
                                                HttpMethod.POST,
                                                new HttpEntity<>(
                                                                Map.of(
                                                                                "replacementLearningId", idC.toString(),
                                                                                "comments", "Concurrent supersede with C."),
                                                                createIfMatchHeaders(oldFixture.get("reviewerToken"), oldVersion)),
                                                Map.class);
                                return HttpStatus.valueOf(res.getStatusCode().value());
                        });

                        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
                        start.countDown();

                        HttpStatus statusB = callB.get(15, TimeUnit.SECONDS);
                        HttpStatus statusC = callC.get(15, TimeUnit.SECONDS);

                        List<HttpStatus> statuses = List.of(statusB, statusC);
                        assertThat(statuses.stream().filter(s -> s == HttpStatus.OK).count()).isEqualTo(1);
                        assertThat(statuses.stream()
                                        .filter(s -> s == HttpStatus.CONFLICT || s == HttpStatus.PRECONDITION_FAILED)
                                        .count()).isEqualTo(1);

                        UUID winnerId = statusB == HttpStatus.OK ? idB : idC;
                        UUID loserId = statusB == HttpStatus.OK ? idC : idB;

                        assertThat(jdbcTemplate.queryForObject(
                                        "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                        String.class, oldId)).isEqualTo("SUPERSEDED");
                        assertThat(jdbcTemplate.queryForObject(
                                        "SELECT superseded_by_learning_id FROM learning_proposals WHERE id = ?",
                                        UUID.class, oldId)).isEqualTo(winnerId);
                        assertThat(jdbcTemplate.queryForObject(
                                        "SELECT supersedes_learning_id FROM learning_proposals WHERE id = ?",
                                        UUID.class, winnerId)).isEqualTo(oldId);
                        assertThat(jdbcTemplate.queryForObject(
                                        "SELECT supersedes_learning_id FROM learning_proposals WHERE id = ?",
                                        UUID.class, loserId)).isNull();
                        assertThat(jdbcTemplate.queryForObject(
                                        "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ? AND action = 'SUPERSEDED'",
                                        Integer.class, oldId)).isEqualTo(1);
                } finally {
                        executor.shutdownNow();
                }
        }

        @Test
        void shouldSerializeConcurrentSupersedeAndRevokeRequests() throws Exception {
                Map<String, String> oldFixture = createDraftProposalFixture();
                Map<String, String> replFixture = createDraftProposalFixture(
                                oldFixture.get("organizationId"),
                                oldFixture.get("projectId"),
                                oldFixture.get("ownerToken"),
                                oldFixture.get("reviewerToken"),
                                oldFixture.get("reviewerId"));

                approveAndIndexForRetrievalTest(oldFixture, "a".repeat(64));
                approveAndIndexForRetrievalTest(replFixture, "b".repeat(64));

                UUID oldId = UUID.fromString(oldFixture.get("proposalId"));
                UUID replId = UUID.fromString(replFixture.get("proposalId"));
                long oldVersion = jdbcTemplate.queryForObject(
                                "SELECT version FROM learning_proposals WHERE id = ?", Long.class, oldId);

                ExecutorService executor = Executors.newFixedThreadPool(2);
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);

                try {
                        Future<HttpStatus> supersedeCall = executor.submit(() -> {
                                ready.countDown();
                                if (!start.await(10, TimeUnit.SECONDS)) {
                                        throw new IllegalStateException("Timed out waiting to start.");
                                }
                                ResponseEntity<Map> res = restTemplate.exchange(
                                                proposalDetailUrl(oldFixture) + "/supersede",
                                                HttpMethod.POST,
                                                new HttpEntity<>(
                                                                Map.of(
                                                                                "replacementLearningId", replId.toString(),
                                                                                "comments", "Concurrent supersede."),
                                                                createIfMatchHeaders(oldFixture.get("reviewerToken"), oldVersion)),
                                                Map.class);
                                return HttpStatus.valueOf(res.getStatusCode().value());
                        });

                        Future<HttpStatus> revokeCall = executor.submit(() -> {
                                ready.countDown();
                                if (!start.await(10, TimeUnit.SECONDS)) {
                                        throw new IllegalStateException("Timed out waiting to start.");
                                }
                                ResponseEntity<Map> res = restTemplate.exchange(
                                                proposalDetailUrl(oldFixture) + "/revoke",
                                                HttpMethod.POST,
                                                new HttpEntity<>(
                                                                Map.of("comments", "Concurrent revoke."),
                                                                createIfMatchHeaders(oldFixture.get("reviewerToken"), oldVersion)),
                                                Map.class);
                                return HttpStatus.valueOf(res.getStatusCode().value());
                        });

                        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
                        start.countDown();

                        HttpStatus supersedeStatus = supersedeCall.get(15, TimeUnit.SECONDS);
                        HttpStatus revokeStatus = revokeCall.get(15, TimeUnit.SECONDS);

                        List<HttpStatus> statuses = List.of(supersedeStatus, revokeStatus);
                        assertThat(statuses.stream().filter(s -> s == HttpStatus.OK).count()).isEqualTo(1);
                        assertThat(statuses.stream()
                                        .filter(s -> s == HttpStatus.CONFLICT || s == HttpStatus.PRECONDITION_FAILED)
                                        .count()).isEqualTo(1);

                        if (supersedeStatus == HttpStatus.OK) {
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                                String.class, oldId)).isEqualTo("SUPERSEDED");
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT superseded_by_learning_id FROM learning_proposals WHERE id = ?",
                                                UUID.class, oldId)).isEqualTo(replId);
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT supersedes_learning_id FROM learning_proposals WHERE id = ?",
                                                UUID.class, replId)).isEqualTo(oldId);
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ? AND action = 'SUPERSEDED'",
                                                Integer.class, oldId)).isEqualTo(1);
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ? AND action = 'REVOKED'",
                                                Integer.class, oldId)).isZero();
                        } else {
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT lifecycle_status FROM learning_proposals WHERE id = ?",
                                                String.class, oldId)).isEqualTo("REVOKED");
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT superseded_by_learning_id FROM learning_proposals WHERE id = ?",
                                                UUID.class, oldId)).isNull();
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT supersedes_learning_id FROM learning_proposals WHERE id = ?",
                                                UUID.class, replId)).isNull();
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ? AND action = 'REVOKED'",
                                                Integer.class, oldId)).isEqualTo(1);
                                assertThat(jdbcTemplate.queryForObject(
                                                "SELECT COUNT(*) FROM learning_reviews WHERE learning_id = ? AND action = 'SUPERSEDED'",
                                                Integer.class, oldId)).isZero();
                        }
                } finally {
                        executor.shutdownNow();
                }
        }

        @Test
        void shouldPaginateLearningProposalsAndFilterEligibleReplacements() {
                Map<String, String> draft = createDraftProposalFixture();
                String orgId = draft.get("organizationId");
                String projectId = draft.get("projectId");
                String ownerToken = draft.get("ownerToken");
                String reviewerToken = draft.get("reviewerToken");
                String reviewerId = draft.get("reviewerId");

                Map<String, String> indexedOne = createDraftProposalFixture(
                                orgId, projectId, ownerToken, reviewerToken, reviewerId);
                Map<String, String> indexedTwo = createDraftProposalFixture(
                                orgId, projectId, ownerToken, reviewerToken, reviewerId);

                approveAndIndexForRetrievalTest(indexedOne, "7".repeat(64));
                approveAndIndexForRetrievalTest(indexedTwo, "8".repeat(64));

                ResponseEntity<Map> page0 = restTemplate.exchange(
                                proposalUrl(orgId, projectId) + "?page=0&size=2",
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(reviewerToken)),
                                Map.class);
                assertThat(page0.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(page0.getBody()).isNotNull();
                assertThat(page0.getBody().get("totalElements")).isEqualTo(3);
                assertThat(page0.getBody().get("totalPages")).isEqualTo(2);
                assertThat((List<?>) page0.getBody().get("content")).hasSize(2);

                ResponseEntity<Map> page1 = restTemplate.exchange(
                                proposalUrl(orgId, projectId) + "?page=1&size=2",
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(reviewerToken)),
                                Map.class);
                assertThat(page1.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(page1.getBody()).isNotNull();
                assertThat((List<?>) page1.getBody().get("content")).hasSize(1);

                ResponseEntity<Map> eligible = restTemplate.exchange(
                                proposalUrl(orgId, projectId) + "?page=0&size=50&eligibleForSupersede=true",
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(reviewerToken)),
                                Map.class);
                assertThat(eligible.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(eligible.getBody()).isNotNull();
                assertThat(eligible.getBody().get("totalElements")).isEqualTo(2);
                List<Map> eligibleContent = (List<Map>) eligible.getBody().get("content");
                assertThat(eligibleContent)
                                .extracting(item -> item.get("id").toString())
                                .containsExactlyInAnyOrder(
                                                indexedOne.get("proposalId"),
                                                indexedTwo.get("proposalId"));

                for (String query : List.of("?page=-1&size=10", "?page=0&size=0", "?page=0&size=51")) {
                        ResponseEntity<Map> invalid = restTemplate.exchange(
                                        proposalUrl(orgId, projectId) + query,
                                        HttpMethod.GET,
                                        new HttpEntity<>(createAuthHeaders(reviewerToken)),
                                        Map.class);
                        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                }
        }

}