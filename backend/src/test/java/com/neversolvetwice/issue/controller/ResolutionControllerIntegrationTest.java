
package com.neversolvetwice.issue.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ResolutionControllerIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                    .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("never_solve_it_twice_resolution_test")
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
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Map<String, String> registerAndLogin() {
        String email = "resolution-" + UUID.randomUUID() + "@example.com";
        String password = "StrongPassword123!";

        ResponseEntity<Map> registration = restTemplate.postForEntity(
                "/api/v1/auth/register",
                Map.of(
                        "email", email,
                        "password", password,
                        "displayName", "Resolution Integration User"),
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
                                "name", "Resolution Test Organization",
                                "slug", "resolution-org-" + UUID.randomUUID()),
                        createAuthHeaders(user.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();

        return response.getBody().get("id").toString();
    }

    private String createProject(String organizationId, String accessToken) {
        HttpHeaders headers = createAuthHeaders(accessToken);

        ResponseEntity<Map> response = restTemplate.exchange(
                "/api/v1/organizations/" + organizationId + "/projects",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "name", "Resolution Test Project",
                                "slug", "resolution-project-" + UUID.randomUUID(),
                                "description", "Project for resolution integration tests"),
                        headers),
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
            String role) {

        addProjectMembership(projectId, user, role, false);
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

    private String submitForVerificationUrl(
            String organizationId,
            String projectId,
            String issueId,
            String resolutionId) {

        return resolutionUrl(organizationId, projectId, issueId)
                + "/" + resolutionId + "/submit-for-verification";
    }

    private String verificationUrl(
            String organizationId,
            String projectId,
            String issueId,
            String resolutionId) {

        return resolutionUrl(organizationId, projectId, issueId)
                + "/" + resolutionId + "/verifications";
    }

    private Map<String, String> validVerificationRequest(String outcome) {
        return Map.of(
                "method", "AUTOMATED_TEST",
                "outcome", outcome,
                "evidenceSummary", "Regression test suite executed successfully.",
                "evidenceReference", "CI-BUILD-123");
    }

    private String createAndSubmitResolution(
            String organizationId,
            String projectId,
            String issueId,
            String accessToken) {

        ResponseEntity<Map> createResponse = createResolution(
                organizationId,
                projectId,
                issueId,
                accessToken);

        assertThat(createResponse.getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        String resolutionId = createResponse.getBody().get("id").toString();

        ResponseEntity<Map> submitResponse = restTemplate.exchange(
                submitForVerificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        createAuthHeaders(accessToken)),
                Map.class);

        assertThat(submitResponse.getStatusCode())
                .isEqualTo(HttpStatus.OK);

        assertThat(submitResponse.getBody().get("status"))
                .isEqualTo("PENDING_VERIFICATION");

        return resolutionId;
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

    private ResponseEntity<Map> createResolution(
            String organizationId,
            String projectId,
            String issueId,
            String accessToken) {

        return restTemplate.exchange(
                resolutionUrl(organizationId, projectId, issueId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validResolutionRequest(),
                        createAuthHeaders(accessToken)),
                Map.class);
    }

    @Test
    void shouldAllowProjectMemberToCreateAndListResolutions() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> contributor = registerAndLogin();

        String organizationId = createOrganization(owner);
        addOrganizationMembership(organizationId, contributor);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId,
                contributor,
                "PROJECT_CONTRIBUTOR");

        String issueId = createIssue(
                organizationId,
                projectId,
                contributor.get("accessToken"));

        // Create a resolution.
        ResponseEntity<Map> createResponse = createResolution(
                organizationId,
                projectId,
                issueId,
                contributor.get("accessToken"));

        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(createResponse.getBody()).isNotNull();

        Map resolution = createResponse.getBody();

        assertThat(resolution.get("organizationId")).isEqualTo(organizationId);
        assertThat(resolution.get("projectId")).isEqualTo(projectId);
        assertThat(resolution.get("issueId")).isEqualTo(issueId);
        assertThat(resolution.get("authorId")).isEqualTo(contributor.get("userId"));
        assertThat(resolution.get("changeSummary"))
                .isEqualTo("Fixed incorrect premium calculation");
        assertThat(resolution.get("status")).isEqualTo("RECORDED");
        assertThat(resolution.get("version")).isEqualTo(0);

        // Retrieve resolution history.
        ResponseEntity<Map> listResponse = restTemplate.exchange(
                resolutionUrl(organizationId, projectId, issueId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(contributor.get("accessToken"))),
                Map.class);

        assertThat(listResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listResponse.getBody()).isNotNull();
        assertThat(listResponse.getBody().get("totalElements")).isEqualTo(1);
        List<Map> listedResolutions = (List<Map>) listResponse.getBody().get("content");
        assertThat(listedResolutions).hasSize(1);

        Map listedResolution = listedResolutions.get(0);

        assertThat(listedResolution.get("id")).isEqualTo(resolution.get("id"));
        assertThat(listedResolution.get("issueId")).isEqualTo(issueId);
    }

    @Test
    void shouldReturnEmptyListWhenIssueHasNoResolutions() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        ResponseEntity<Map> response = restTemplate.exchange(
                resolutionUrl(organizationId, projectId, issueId),
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("totalElements")).isEqualTo(0);
        assertThat((List<?>) response.getBody().get("content")).isEmpty();
    }

    @Test
    void shouldForbidOrganizationMemberWithoutProjectMembership() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> organizationMember = registerAndLogin();

        String organizationId = createOrganization(owner);
        addOrganizationMembership(organizationId, organizationMember);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        ResponseEntity<Map> response = createResolution(
                organizationId,
                projectId,
                issueId,
                organizationMember.get("accessToken"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldReturn404WhenAccessingIssueThroughAnotherProjectUrl() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);

        String firstProjectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String secondProjectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                secondProjectId,
                owner.get("accessToken"));

        ResponseEntity<Map> response = createResolution(
                organizationId,
                firstProjectId,
                issueId,
                owner.get("accessToken"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectResolutionCreationForArchivedProject() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        jdbcTemplate.update(
                "UPDATE projects SET status = 'ARCHIVED' WHERE id = ?",
                UUID.fromString(projectId));

        ResponseEntity<Map> response = createResolution(
                organizationId,
                projectId,
                issueId,
                owner.get("accessToken"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void shouldReturn401WhenCreatingResolutionWithoutAuthentication() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        ResponseEntity<Map> response = restTemplate.postForEntity(
                resolutionUrl(organizationId, projectId, issueId),
                validResolutionRequest(),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturn401WhenListingResolutionsWithoutAuthentication() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        ResponseEntity<Map> response = restTemplate.exchange(
                resolutionUrl(organizationId, projectId, issueId),
                HttpMethod.GET,
                HttpEntity.EMPTY,
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturn400WhenResolutionSummaryIsBlank() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        Map<String, String> invalidRequest = Map.of(
                "changeSummary", " ",
                "resolutionSteps", "Valid resolution steps");

        ResponseEntity<Map> response = restTemplate.exchange(
                resolutionUrl(organizationId, projectId, issueId),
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
    void shouldReturn400WhenResolutionStepsAreBlank() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        Map<String, String> invalidRequest = Map.of(
                "changeSummary", "Valid change summary",
                "resolutionSteps", " ");

        ResponseEntity<Map> response = restTemplate.exchange(
                resolutionUrl(organizationId, projectId, issueId),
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
    void shouldAllowProjectMemberToSubmitResolutionForVerification() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> contributor = registerAndLogin();

        String organizationId = createOrganization(owner);

        addOrganizationMembership(organizationId, contributor);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId,
                contributor,
                "PROJECT_CONTRIBUTOR");

        String issueId = createIssue(
                organizationId,
                projectId,
                contributor.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                contributor.get("accessToken"));

        assertThat(resolutionId).isNotBlank();
    }

    @Test
    void shouldForbidVerificationByProjectMemberWithoutReviewPermission() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();
        Map<String, String> member = registerAndLogin();

        String organizationId = createOrganization(owner);

        addOrganizationMembership(organizationId, author);
        addOrganizationMembership(organizationId, member);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId, author, "PROJECT_CONTRIBUTOR", false);

        addProjectMembership(
                projectId, member, "PROJECT_CONTRIBUTOR", false);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        ResponseEntity<Map> response = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("SUCCESS"),
                        createAuthHeaders(member.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldVerifyResolutionAndAutomaticallyResolveIssue() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();
        Map<String, String> reviewer = registerAndLogin();

        String organizationId = createOrganization(owner);

        addOrganizationMembership(organizationId, author);
        addOrganizationMembership(organizationId, reviewer);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId, author, "PROJECT_CONTRIBUTOR", false);

        addProjectMembership(
                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        // Reviewer verifies the resolution successfully.
        ResponseEntity<Map> verificationResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("SUCCESS"),
                        createAuthHeaders(reviewer.get("accessToken"))),
                Map.class);

        assertThat(verificationResponse.getStatusCode())
                .isEqualTo(HttpStatus.OK);

        assertThat(verificationResponse.getBody()).isNotNull();
        assertThat(verificationResponse.getBody().get("status"))
                .isEqualTo("VERIFIED");

        // The issue should automatically become RESOLVED.
        ResponseEntity<Map> issueResponse = restTemplate.exchange(
                issueUrl(organizationId, projectId) + "/" + issueId,
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(author.get("accessToken"))),
                Map.class);

        assertThat(issueResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(issueResponse.getBody()).isNotNull();
        assertThat(issueResponse.getBody().get("status"))
                .isEqualTo("RESOLVED");

        // Verify that the evidence was persisted.
        ResponseEntity<List> historyResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(author.get("accessToken"))),
                List.class);

        assertThat(historyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(historyResponse.getBody()).hasSize(1);

        Map verificationRecord = (Map) historyResponse.getBody().get(0);

        assertThat(verificationRecord.get("verifierId"))
                .isEqualTo(reviewer.get("userId"));

        assertThat(verificationRecord.get("outcome")).isEqualTo("SUCCESS");
        assertThat(verificationRecord.get("method")).isEqualTo("AUTOMATED_TEST");
        assertThat(verificationRecord.get("evidenceReference"))
                .isEqualTo("CI-BUILD-123");
    }

    @Test
    void shouldForbidAuthorFromVerifyingOwnResolution() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();

        String organizationId = createOrganization(owner);

        addOrganizationMembership(organizationId, author);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        // Author has review permission, but must not verify their own work.
        addProjectMembership(
                projectId, author, "PROJECT_CONTRIBUTOR", true);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        ResponseEntity<Map> response = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("SUCCESS"),
                        createAuthHeaders(author.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldMarkResolutionAsFailedWhenVerificationFails() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();
        Map<String, String> reviewer = registerAndLogin();

        String organizationId = createOrganization(owner);

        addOrganizationMembership(organizationId, author);
        addOrganizationMembership(organizationId, reviewer);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId, author, "PROJECT_CONTRIBUTOR", false);

        addProjectMembership(
                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        ResponseEntity<Map> response = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("FAILURE"),
                        createAuthHeaders(reviewer.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("status"))
                .isEqualTo("VERIFICATION_FAILED");

        // Failed verification must not resolve the issue.
        ResponseEntity<Map> issueResponse = restTemplate.exchange(
                issueUrl(organizationId, projectId) + "/" + issueId,
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(author.get("accessToken"))),
                Map.class);

        assertThat(issueResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(issueResponse.getBody().get("status")).isEqualTo("OPEN");

        // Verify that the failed attempt was recorded.
        ResponseEntity<List> historyResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(author.get("accessToken"))),
                List.class);

        assertThat(historyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(historyResponse.getBody()).hasSize(1);

        Map record = (Map) historyResponse.getBody().get(0);

        assertThat(record.get("outcome")).isEqualTo("FAILURE");
    }

    @Test
    void shouldAllowFailedResolutionToBeResubmittedAndVerified() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();
        Map<String, String> firstReviewer = registerAndLogin();
        Map<String, String> secondReviewer = registerAndLogin();

        String organizationId = createOrganization(owner);

        addOrganizationMembership(organizationId, author);
        addOrganizationMembership(organizationId, firstReviewer);
        addOrganizationMembership(organizationId, secondReviewer);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId, author, "PROJECT_CONTRIBUTOR", false);

        addProjectMembership(
                projectId, firstReviewer, "PROJECT_CONTRIBUTOR", true);

        addProjectMembership(
                projectId, secondReviewer, "PROJECT_CONTRIBUTOR", true);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        // First reviewer rejects the resolution.
        ResponseEntity<Map> failureResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("FAILURE"),
                        createAuthHeaders(firstReviewer.get("accessToken"))),
                Map.class);

        assertThat(failureResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(failureResponse.getBody().get("status"))
                .isEqualTo("VERIFICATION_FAILED");

        // Author resubmits the failed resolution.
        ResponseEntity<Map> submitResponse = restTemplate.exchange(
                submitForVerificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        createAuthHeaders(author.get("accessToken"))),
                Map.class);

        assertThat(submitResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(submitResponse.getBody().get("status"))
                .isEqualTo("PENDING_VERIFICATION");

        // Second reviewer approves the corrected resolution.
        ResponseEntity<Map> successResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("SUCCESS"),
                        createAuthHeaders(secondReviewer.get("accessToken"))),
                Map.class);

        assertThat(successResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(successResponse.getBody().get("status"))
                .isEqualTo("VERIFIED");

        // Issue should now be resolved.
        ResponseEntity<Map> issueResponse = restTemplate.exchange(
                issueUrl(organizationId, projectId) + "/" + issueId,
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(author.get("accessToken"))),
                Map.class);

        assertThat(issueResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(issueResponse.getBody().get("status"))
                .isEqualTo("RESOLVED");

        // Both verification attempts must remain in history.
        ResponseEntity<List> historyResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(author.get("accessToken"))),
                List.class);

        assertThat(historyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(historyResponse.getBody()).hasSize(2);
    }

    @Test
    void shouldReturn404WhenResolutionIsAccessedThroughWrongIssueUrl() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String firstIssueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        String secondIssueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                firstIssueId,
                owner.get("accessToken"));

        // Attempt verification through the wrong issue URL.
        ResponseEntity<Map> verifyResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, secondIssueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("SUCCESS"),
                        createAuthHeaders(owner.get("accessToken"))),
                Map.class);

        assertThat(verifyResponse.getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // Attempt to retrieve history through the wrong issue URL.
        ResponseEntity<Map> historyResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, secondIssueId, resolutionId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(owner.get("accessToken"))),
                Map.class);

        assertThat(historyResponse.getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldPreventDuplicateVerificationOfVerifiedResolution() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();
        Map<String, String> reviewer = registerAndLogin();

        String organizationId = createOrganization(owner);

        addOrganizationMembership(organizationId, author);
        addOrganizationMembership(organizationId, reviewer);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId, author, "PROJECT_CONTRIBUTOR", false);

        addProjectMembership(
                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        // First verification succeeds.
        ResponseEntity<Map> firstResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("SUCCESS"),
                        createAuthHeaders(reviewer.get("accessToken"))),
                Map.class);

        assertThat(firstResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(firstResponse.getBody().get("status")).isEqualTo("VERIFIED");

        // A second verification attempt must be rejected.
        ResponseEntity<Map> secondResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("SUCCESS"),
                        createAuthHeaders(reviewer.get("accessToken"))),
                Map.class);

        assertThat(secondResponse.getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        // Only the original verification record should exist.
        ResponseEntity<List> historyResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(author.get("accessToken"))),
                List.class);

        assertThat(historyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(historyResponse.getBody()).hasSize(1);
    }

    @Test
    void shouldPreventDirectSqlUpdatesAndDeletesOfVerificationRecords() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();
        Map<String, String> reviewer = registerAndLogin();

        String organizationId = createOrganization(owner);

        addOrganizationMembership(organizationId, author);
        addOrganizationMembership(organizationId, reviewer);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId, author, "PROJECT_CONTRIBUTOR", false);

        addProjectMembership(
                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        // Create a successful verification record.
        ResponseEntity<Map> verificationResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("SUCCESS"),
                        createAuthHeaders(reviewer.get("accessToken"))),
                Map.class);

        assertThat(verificationResponse.getStatusCode())
                .isEqualTo(HttpStatus.OK);

        // Retrieve the actual verification record ID from PostgreSQL.
        UUID verificationId = jdbcTemplate.queryForObject(
                """
                        SELECT id
                        FROM verification_records
                        WHERE resolution_id = ?
                        """,
                UUID.class,
                UUID.fromString(resolutionId));

        assertThat(verificationId).isNotNull();

        String originalEvidence = jdbcTemplate.queryForObject(
                """
                        SELECT evidence_summary
                        FROM verification_records
                        WHERE id = ?
                        """,
                String.class,
                verificationId);

        // Direct SQL UPDATE must be rejected by the database trigger.
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                        UPDATE verification_records
                        SET evidence_summary = ?
                        WHERE id = ?
                        """,
                "Tampered evidence",
                verificationId))
                .isInstanceOf(DataAccessException.class);

        // The original evidence must remain unchanged.
        String evidenceAfterUpdateAttempt = jdbcTemplate.queryForObject(
                """
                        SELECT evidence_summary
                        FROM verification_records
                        WHERE id = ?
                        """,
                String.class,
                verificationId);

        assertThat(evidenceAfterUpdateAttempt)
                .isEqualTo(originalEvidence);

        // Direct SQL DELETE must also be rejected.
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                        DELETE FROM verification_records
                        WHERE id = ?
                        """,
                verificationId))
                .isInstanceOf(DataAccessException.class);

        // The verification record must still exist.
        Integer remainingRecords = jdbcTemplate.queryForObject(
                """
                        SELECT COUNT(*)
                        FROM verification_records
                        WHERE id = ?
                        """,
                Integer.class,
                verificationId);

        assertThat(remainingRecords).isEqualTo(1);
    }

    @Test
    void shouldRejectResolutionSubmissionForArchivedProject() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();

        String organizationId = createOrganization(owner);
        addOrganizationMembership(organizationId, author);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId, author, "PROJECT_CONTRIBUTOR", false);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        ResponseEntity<Map> createResponse = createResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        assertThat(createResponse.getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        String resolutionId = createResponse.getBody().get("id").toString();

        // Archive the project after creating the resolution.
        jdbcTemplate.update(
                "UPDATE projects SET status = 'ARCHIVED' WHERE id = ?",
                UUID.fromString(projectId));

        ResponseEntity<Map> submitResponse = restTemplate.exchange(
                submitForVerificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        createAuthHeaders(author.get("accessToken"))),
                Map.class);

        assertThat(submitResponse.getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void shouldRejectVerificationForArchivedProject() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();
        Map<String, String> reviewer = registerAndLogin();

        String organizationId = createOrganization(owner);

        addOrganizationMembership(organizationId, author);
        addOrganizationMembership(organizationId, reviewer);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId, author, "PROJECT_CONTRIBUTOR", false);

        addProjectMembership(
                projectId, reviewer, "PROJECT_CONTRIBUTOR", true);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        // Archive the project after submission.
        jdbcTemplate.update(
                "UPDATE projects SET status = 'ARCHIVED' WHERE id = ?",
                UUID.fromString(projectId));

        ResponseEntity<Map> verifyResponse = restTemplate.exchange(
                verificationUrl(
                        organizationId, projectId, issueId, resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validVerificationRequest("SUCCESS"),
                        createAuthHeaders(reviewer.get("accessToken"))),
                Map.class);

        assertThat(verifyResponse.getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        // No verification record should have been created.
        Integer verificationCount = jdbcTemplate.queryForObject(
                """
                        SELECT COUNT(*)
                        FROM verification_records
                        WHERE resolution_id = ?
                        """,
                Integer.class,
                UUID.fromString(resolutionId));

        assertThat(verificationCount).isZero();
    }

    @Test
    void shouldRejectResolutionSubmissionThroughWrongIssueUrl() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String firstIssueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        String secondIssueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                firstIssueId,
                owner.get("accessToken"));

        // Attempt to submit the first issue's resolution
        // using the second issue's URL.
        ResponseEntity<Map> response = restTemplate.exchange(
                submitForVerificationUrl(
                        organizationId,
                        projectId,
                        secondIssueId,
                        resolutionId),
                HttpMethod.POST,
                new HttpEntity<>(
                        createAuthHeaders(owner.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void concurrentVerificationAllowsOnlyOneReviewerToVerifyResolution()
            throws Exception {

        // Arrange: create the organization owner and three additional users.
        Map<String, String> owner = registerAndLogin();
        Map<String, String> author = registerAndLogin();
        Map<String, String> reviewerOne = registerAndLogin();
        Map<String, String> reviewerTwo = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        // Give all three users organization membership.
        addOrganizationMembership(organizationId, author);
        addOrganizationMembership(organizationId, reviewerOne);
        addOrganizationMembership(organizationId, reviewerTwo);

        // The author can create resolutions but cannot review.
        addProjectMembership(projectId, author, "PROJECT_CONTRIBUTOR", false);

        // Both reviewers have review permission.
        addProjectMembership(projectId, reviewerOne, "PROJECT_CONTRIBUTOR", true);
        addProjectMembership(projectId, reviewerTwo, "PROJECT_CONTRIBUTOR", true);

        String issueId = createIssue(
                organizationId,
                projectId,
                author.get("accessToken"));

        String resolutionId = createAndSubmitResolution(
                organizationId,
                projectId,
                issueId,
                author.get("accessToken"));

        String url = verificationUrl(
                organizationId,
                projectId,
                issueId,
                resolutionId);

        // Arrange two requests that will start together.
        CountDownLatch startSignal = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<ResponseEntity<Map>> firstRequest = executor.submit(() -> {
                startSignal.await();

                return restTemplate.exchange(
                        url,
                        HttpMethod.POST,
                        new HttpEntity<>(
                                validVerificationRequest("SUCCESS"),
                                createAuthHeaders(reviewerOne.get("accessToken"))),
                        Map.class);
            });

            Future<ResponseEntity<Map>> secondRequest = executor.submit(() -> {
                startSignal.await();

                return restTemplate.exchange(
                        url,
                        HttpMethod.POST,
                        new HttpEntity<>(
                                validVerificationRequest("SUCCESS"),
                                createAuthHeaders(reviewerTwo.get("accessToken"))),
                        Map.class);
            });

            // Release both requests simultaneously.
            startSignal.countDown();

            ResponseEntity<Map> firstResponse = firstRequest.get(30, TimeUnit.SECONDS);

            ResponseEntity<Map> secondResponse = secondRequest.get(30, TimeUnit.SECONDS);

            // Exactly one reviewer must succeed.
            assertThat(List.of(
                    firstResponse.getStatusCode(),
                    secondResponse.getStatusCode()))
                    .containsExactlyInAnyOrder(
                            HttpStatus.OK,
                            HttpStatus.CONFLICT);

        } finally {
            executor.shutdownNow();
        }

        // Only one verification record must exist.
        Long verificationCount = jdbcTemplate.queryForObject(
                """
                        SELECT COUNT(*)
                        FROM verification_records
                        WHERE resolution_id = ?
                        """,
                Long.class,
                UUID.fromString(resolutionId));

        assertThat(verificationCount).isEqualTo(1L);
    }

    @Test
    void shouldPaginateIssueResolutionsAndRejectInvalidParameters() {
        Map<String, String> owner = registerAndLogin();
        String organizationId = createOrganization(owner);
        String projectId = createProject(organizationId, owner.get("accessToken"));
        String issueId = createIssue(organizationId, projectId, owner.get("accessToken"));

        for (int i = 0; i < 3; i++) {
            ResponseEntity<Map> created = restTemplate.exchange(
                    resolutionUrl(organizationId, projectId, issueId),
                    HttpMethod.POST,
                    new HttpEntity<>(
                            Map.of(
                                    "changeSummary", "Resolution attempt " + i,
                                    "resolutionSteps", "Applied fix step " + i),
                            createAuthHeaders(owner.get("accessToken"))),
                    Map.class);
            assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }

        ResponseEntity<Map> page0 = restTemplate.exchange(
                resolutionUrl(organizationId, projectId, issueId) + "?page=0&size=2",
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                Map.class);
        assertThat(page0.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page0.getBody()).isNotNull();
        assertThat(page0.getBody().get("totalElements")).isEqualTo(3);
        assertThat(page0.getBody().get("totalPages")).isEqualTo(2);
        assertThat((List<?>) page0.getBody().get("content")).hasSize(2);

        ResponseEntity<Map> page1 = restTemplate.exchange(
                resolutionUrl(organizationId, projectId, issueId) + "?page=1&size=2",
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                Map.class);
        assertThat(page1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page1.getBody()).isNotNull();
        assertThat((List<?>) page1.getBody().get("content")).hasSize(1);

        for (String query : List.of("?page=-1&size=10", "?page=0&size=0", "?page=0&size=51")) {
            ResponseEntity<Map> invalid = restTemplate.exchange(
                    resolutionUrl(organizationId, projectId, issueId) + query,
                    HttpMethod.GET,
                    new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                    Map.class);
            assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
    }
}
