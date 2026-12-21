
package com.neversolvetwice.issue.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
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

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class IssueAnalysisControllerIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                    .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("never_solve_it_twice_analysis_test")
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
        String email = "analysis-" + UUID.randomUUID() + "@example.com";
        String password = "StrongPassword123!";

        ResponseEntity<Map> registration = restTemplate.postForEntity(
                "/api/v1/auth/register",
                Map.of(
                        "email", email,
                        "password", password,
                        "displayName", "Analysis Integration User"),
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
                                "name", "Analysis Test Organization",
                                "slug", "analysis-org-" + UUID.randomUUID()),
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
                                "name", "Analysis Test Project",
                                "slug", "analysis-project-" + UUID.randomUUID(),
                                "description", "Project for analysis integration tests"),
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
            String role) {

        jdbcTemplate.update(
                """
                        INSERT INTO project_memberships (
                            id, project_id, user_id, role, can_review, created_at
                        )
                        VALUES (?, ?, ?, ?, FALSE, CURRENT_TIMESTAMP)
                        """,
                UUID.randomUUID(),
                UUID.fromString(projectId),
                UUID.fromString(user.get("userId")),
                role);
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

    private String analysisUrl(
            String organizationId,
            String projectId,
            String issueId) {

        return issueUrl(organizationId, projectId)
                + "/" + issueId + "/analyses";
    }

    private String createIssue(
            String organizationId,
            String projectId,
            String accessToken) {

        Map<String, String> request = Map.of(
                "title", "Incorrect premium calculation",
                "description", "The premium calculation produces an incorrect amount.",
                "component", "premium",
                "errorSignature", "PREMIUM_CALCULATION_ERROR",
                "environment", "Production",
                "affectedVersion", "1.0.0");

        ResponseEntity<Map> response = restTemplate.exchange(
                issueUrl(organizationId, projectId),
                HttpMethod.POST,
                new HttpEntity<>(
                        request,
                        createAuthHeaders(accessToken)),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();

        return response.getBody().get("id").toString();
    }

    private ResponseEntity<Map> requestAnalysis(
            String organizationId,
            String projectId,
            String issueId,
            String accessToken) {

        return restTemplate.exchange(
                analysisUrl(organizationId, projectId, issueId),
                HttpMethod.POST,
                new HttpEntity<>(createAuthHeaders(accessToken)),
                Map.class);
    }

    @Test
    void shouldAllowProjectMemberToRequestAndRetrieveAnalysis() {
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

        ResponseEntity<Map> createResponse = requestAnalysis(
                organizationId,
                projectId,
                issueId,
                contributor.get("accessToken"));

        assertThat(createResponse.getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        assertThat(createResponse.getBody()).isNotNull();

        Map analysis = createResponse.getBody();
        String analysisId = analysis.get("id").toString();

        assertThat(analysis.get("organizationId")).isEqualTo(organizationId);
        assertThat(analysis.get("projectId")).isEqualTo(projectId);
        assertThat(analysis.get("issueId")).isEqualTo(issueId);
        assertThat(analysis.get("requestedBy"))
                .isEqualTo(contributor.get("userId"));
        assertThat(analysis.get("status")).isEqualTo("QUEUED");
        assertThat(analysis.get("attemptNumber")).isEqualTo(1);
        assertThat(analysis.get("version")).isEqualTo(0);

        // Retrieve the individual analysis.
        ResponseEntity<Map> getResponse = restTemplate.exchange(
                analysisUrl(organizationId, projectId, issueId)
                        + "/" + analysisId,
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(contributor.get("accessToken"))),
                Map.class);

        assertThat(getResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getResponse.getBody()).isNotNull();
        assertThat(getResponse.getBody().get("id")).isEqualTo(analysisId);
    }

    @Test
    void shouldAllowProjectMemberToRetrieveAnalysisHistory() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        ResponseEntity<Map> createResponse = requestAnalysis(
                organizationId,
                projectId,
                issueId,
                owner.get("accessToken"));

        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<List> historyResponse = restTemplate.exchange(
                analysisUrl(organizationId, projectId, issueId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(owner.get("accessToken"))),
                List.class);

        assertThat(historyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(historyResponse.getBody()).hasSize(1);

        Map analysis = (Map) historyResponse.getBody().get(0);

        assertThat(analysis.get("issueId")).isEqualTo(issueId);
        assertThat(analysis.get("attemptNumber")).isEqualTo(1);
        assertThat(analysis.get("status")).isEqualTo("QUEUED");
    }

    @Test
    void shouldReturnEmptyHistoryWhenNoAnalysisExists() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        ResponseEntity<List> response = restTemplate.exchange(
                analysisUrl(organizationId, projectId, issueId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(owner.get("accessToken"))),
                List.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull().isEmpty();
    }

    @Test
    void shouldRejectDuplicateActiveAnalysisRequests() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        ResponseEntity<Map> firstResponse = requestAnalysis(
                organizationId,
                projectId,
                issueId,
                owner.get("accessToken"));

        assertThat(firstResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<Map> secondResponse = requestAnalysis(
                organizationId,
                projectId,
                issueId,
                owner.get("accessToken"));

        assertThat(secondResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<List> historyResponse = restTemplate.exchange(
                analysisUrl(organizationId, projectId, issueId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(owner.get("accessToken"))),
                List.class);

        assertThat(historyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(historyResponse.getBody()).hasSize(1);
    }

    @Test
    void shouldCreateNextAttemptAfterPreviousAttemptFails() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String issueId = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        ResponseEntity<Map> firstResponse = requestAnalysis(
                organizationId,
                projectId,
                issueId,
                owner.get("accessToken"));

        assertThat(firstResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        String firstAnalysisId = firstResponse.getBody().get("id").toString();

        // Simulate a failed worker execution.
        // The real worker and AI provider will be implemented later.
        jdbcTemplate.update(
                """
                        UPDATE issue_analyses
                        SET status = 'FAILED',
                            started_at = CURRENT_TIMESTAMP,
                            completed_at = CURRENT_TIMESTAMP,
                            error_code = 'TEST_FAILURE',
                            error_message = 'Simulated worker failure'
                        WHERE id = ?
                        """,
                UUID.fromString(firstAnalysisId));

        ResponseEntity<Map> secondResponse = requestAnalysis(
                organizationId,
                projectId,
                issueId,
                owner.get("accessToken"));

        assertThat(secondResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(secondResponse.getBody()).isNotNull();
        assertThat(secondResponse.getBody().get("attemptNumber")).isEqualTo(2);

        ResponseEntity<List> historyResponse = restTemplate.exchange(
                analysisUrl(organizationId, projectId, issueId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(owner.get("accessToken"))),
                List.class);

        assertThat(historyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(historyResponse.getBody()).hasSize(2);

        Map latest = (Map) historyResponse.getBody().get(0);
        Map previous = (Map) historyResponse.getBody().get(1);

        assertThat(latest.get("attemptNumber")).isEqualTo(2);
        assertThat(latest.get("status")).isEqualTo("QUEUED");

        assertThat(previous.get("attemptNumber")).isEqualTo(1);
        assertThat(previous.get("status")).isEqualTo("FAILED");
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

        ResponseEntity<Map> response = requestAnalysis(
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

        ResponseEntity<Map> response = requestAnalysis(
                organizationId,
                firstProjectId,
                issueId,
                owner.get("accessToken"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectAnalysisRequestForArchivedProject() {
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

        ResponseEntity<Map> response = requestAnalysis(
                organizationId,
                projectId,
                issueId,
                owner.get("accessToken"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void shouldReturn401WhenRequestingAnalysisWithoutAuthentication() {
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
                analysisUrl(organizationId, projectId, issueId),
                null,
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturn404WhenRetrievingAnalysisThroughWrongIssueUrl() {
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

        ResponseEntity<Map> createResponse = requestAnalysis(
                organizationId,
                projectId,
                firstIssueId,
                owner.get("accessToken"));

        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        String analysisId = createResponse.getBody().get("id").toString();

        ResponseEntity<Map> response = restTemplate.exchange(
                analysisUrl(organizationId, projectId, secondIssueId)
                        + "/" + analysisId,
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(owner.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
