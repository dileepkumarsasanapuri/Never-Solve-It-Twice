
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
class IssueControllerIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                    .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("never_solve_it_twice_issue_test")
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
        String email = "issue-" + UUID.randomUUID() + "@example.com";
        String password = "StrongPassword123!";

        ResponseEntity<Map> registration = restTemplate.postForEntity(
                "/api/v1/auth/register",
                Map.of(
                        "email", email,
                        "password", password,
                        "displayName", "Issue Integration User"),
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
                                "name", "Issue Test Organization",
                                "slug", "issue-org-" + UUID.randomUUID()),
                        createAuthHeaders(user.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();

        return response.getBody().get("id").toString();
    }

    private String createProject(
            String organizationId,
            String accessToken) {

        HttpHeaders headers = createAuthHeaders(accessToken);
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<Map> response = restTemplate.exchange(
                "/api/v1/organizations/" + organizationId + "/projects",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "name", "Issue Test Project",
                                "slug", "issue-project-" + UUID.randomUUID(),
                                "description", "Project for issue integration tests"),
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

    private Map<String, String> validIssueRequest() {
        return Map.of(
                "title", "Login fails after token refresh",
                "description",
                "Users receive an unauthorized response after refreshing their access token.",
                "component", "authentication",
                "errorSignature", "TOKEN_REFRESH_FAILURE",
                "environment", "Production",
                "affectedVersion", "1.0.0");
    }

    private ResponseEntity<Map> createIssue(
            String organizationId,
            String projectId,
            String accessToken) {

        return restTemplate.exchange(
                issueUrl(organizationId, projectId),
                HttpMethod.POST,
                new HttpEntity<>(
                        validIssueRequest(),
                        createAuthHeaders(accessToken)),
                Map.class);
    }

    @Test
    void shouldAllowProjectContributorToCreateListAndRetrieveIssue() {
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

        // 1. Contributor creates an issue.
        ResponseEntity<Map> createResponse = createIssue(
                organizationId,
                projectId,
                contributor.get("accessToken"));

        assertThat(createResponse.getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(createResponse.getBody()).isNotNull();

        Map issue = createResponse.getBody();
        String issueId = issue.get("id").toString();

        assertThat(issue.get("organizationId")).isEqualTo(organizationId);
        assertThat(issue.get("projectId")).isEqualTo(projectId);
        assertThat(issue.get("createdBy")).isEqualTo(contributor.get("userId"));
        assertThat(issue.get("title")).isEqualTo("Login fails after token refresh");
        assertThat(issue.get("status")).isEqualTo("OPEN");
        assertThat(issue.get("version")).isEqualTo(0);

        // 2. Contributor lists project issues.
        ResponseEntity<Map> listResponse = restTemplate.exchange(
                issueUrl(organizationId, projectId),
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(contributor.get("accessToken"))),
                Map.class);

        assertThat(listResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listResponse.getBody()).isNotNull();
        assertThat(listResponse.getBody().get("totalElements")).isEqualTo(1);
        List<Map> listedIssues = (List<Map>) listResponse.getBody().get("content");
        assertThat(listedIssues).hasSize(1);

        Map listedIssue = listedIssues.get(0);
        assertThat(listedIssue.get("id")).isEqualTo(issueId);

        // 3. Contributor retrieves the individual issue.
        ResponseEntity<Map> getResponse = restTemplate.exchange(
                issueUrl(organizationId, projectId) + "/" + issueId,
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(contributor.get("accessToken"))),
                Map.class);

        assertThat(getResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getResponse.getBody()).isNotNull();
        assertThat(getResponse.getBody().get("id")).isEqualTo(issueId);
    }

    @Test
    void shouldForbidProjectViewerFromCreatingIssue() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> viewer = registerAndLogin();

        String organizationId = createOrganization(owner);
        addOrganizationMembership(organizationId, viewer);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        addProjectMembership(
                projectId,
                viewer,
                "PROJECT_VIEWER");

        ResponseEntity<Map> response = createIssue(
                organizationId,
                projectId,
                viewer.get("accessToken"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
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

        ResponseEntity<Map> response = createIssue(
                organizationId,
                projectId,
                organizationMember.get("accessToken"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("code")).isEqualTo("FORBIDDEN");
    }

    @Test
    void shouldAllowReadingButRejectCreatingIssuesForArchivedProject() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        // Create an issue while the project is active.
        ResponseEntity<Map> createResponse = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String issueId = createResponse.getBody().get("id").toString();

        // Archive the project.
        jdbcTemplate.update(
                "UPDATE projects SET status = 'ARCHIVED' WHERE id = ?",
                UUID.fromString(projectId));

        // New issue creation must be rejected.
        ResponseEntity<Map> secondCreateResponse = createIssue(
                organizationId,
                projectId,
                owner.get("accessToken"));

        assertThat(secondCreateResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Existing issue must remain readable.
        ResponseEntity<Map> getResponse = restTemplate.exchange(
                issueUrl(organizationId, projectId) + "/" + issueId,
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                Map.class);

        assertThat(getResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getResponse.getBody()).isNotNull();
        assertThat(getResponse.getBody().get("id")).isEqualTo(issueId);
    }

    @Test
    void shouldReturn401WhenCreatingIssueWithoutAuthentication() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        ResponseEntity<Map> response = restTemplate.postForEntity(
                issueUrl(organizationId, projectId),
                validIssueRequest(),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturn400WhenIssueTitleIsBlank() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        Map<String, String> invalidRequest = Map.of(
                "title", " ",
                "description", "A valid issue description");

        ResponseEntity<Map> response = restTemplate.exchange(
                issueUrl(organizationId, projectId),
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
    void shouldForbidOrganizationMemberWithoutProjectMembershipFromListingIssues() {
        Map<String, String> owner = registerAndLogin();
        Map<String, String> organizationMember = registerAndLogin();

        String organizationId = createOrganization(owner);
        addOrganizationMembership(organizationId, organizationMember);

        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        ResponseEntity<Map> response = restTemplate.exchange(
                issueUrl(organizationId, projectId),
                HttpMethod.GET,
                new HttpEntity<>(
                        createAuthHeaders(organizationMember.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldReturn404WhenRetrievingIssueThroughAnotherProjectUrl() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);

        String firstProjectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String secondProjectId = createProject(
                organizationId,
                owner.get("accessToken"));

        // Create the issue under the second project.
        ResponseEntity<Map> createResponse = createIssue(
                organizationId,
                secondProjectId,
                owner.get("accessToken"));

        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        String issueId = createResponse.getBody().get("id").toString();

        // Attempt to retrieve it through the first project's URL.
        ResponseEntity<Map> response = restTemplate.exchange(
                issueUrl(organizationId, firstProjectId) + "/" + issueId,
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldReturnOnlyIssuesBelongingToRequestedProject() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);

        String firstProjectId = createProject(
                organizationId,
                owner.get("accessToken"));

        String secondProjectId = createProject(
                organizationId,
                owner.get("accessToken"));

        // Create one issue in each project.
        ResponseEntity<Map> firstIssueResponse = createIssue(
                organizationId,
                firstProjectId,
                owner.get("accessToken"));

        ResponseEntity<Map> secondIssueResponse = createIssue(
                organizationId,
                secondProjectId,
                owner.get("accessToken"));

        assertThat(firstIssueResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(secondIssueResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        String firstIssueId = firstIssueResponse.getBody().get("id").toString();
        String secondIssueId = secondIssueResponse.getBody().get("id").toString();

        // List issues for the first project.
        ResponseEntity<Map> firstListResponse = restTemplate.exchange(
                issueUrl(organizationId, firstProjectId),
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                Map.class);

        assertThat(firstListResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(firstListResponse.getBody()).isNotNull();
        assertThat(firstListResponse.getBody().get("totalElements")).isEqualTo(1);
        List<Map> firstListedIssues = (List<Map>) firstListResponse.getBody().get("content");
        assertThat(firstListedIssues).hasSize(1);

        Map firstListedIssue = firstListedIssues.get(0);
        assertThat(firstListedIssue.get("id")).isEqualTo(firstIssueId);
        assertThat(firstListedIssue.get("projectId")).isEqualTo(firstProjectId);

        // List issues for the second project.
        ResponseEntity<Map> secondListResponse = restTemplate.exchange(
                issueUrl(organizationId, secondProjectId),
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                Map.class);

        assertThat(secondListResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secondListResponse.getBody()).isNotNull();
        assertThat(secondListResponse.getBody().get("totalElements")).isEqualTo(1);
        List<Map> secondListedIssues = (List<Map>) secondListResponse.getBody().get("content");
        assertThat(secondListedIssues).hasSize(1);

        Map secondListedIssue = secondListedIssues.get(0);
        assertThat(secondListedIssue.get("id")).isEqualTo(secondIssueId);
        assertThat(secondListedIssue.get("projectId")).isEqualTo(secondProjectId);
    }

    @Test
    void shouldReturn401WhenListingIssuesWithoutAuthentication() {
        Map<String, String> owner = registerAndLogin();

        String organizationId = createOrganization(owner);
        String projectId = createProject(
                organizationId,
                owner.get("accessToken"));

        ResponseEntity<Map> response = restTemplate.exchange(
                issueUrl(organizationId, projectId),
                HttpMethod.GET,
                HttpEntity.EMPTY,
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldPaginateProjectIssuesAndRejectInvalidParameters() {
        Map<String, String> owner = registerAndLogin();
        String organizationId = createOrganization(owner);
        String projectId = createProject(organizationId, owner.get("accessToken"));

        String first = createIssue(organizationId, projectId, owner.get("accessToken"))
                .getBody().get("id").toString();
        String second = createIssue(organizationId, projectId, owner.get("accessToken"))
                .getBody().get("id").toString();
        String third = createIssue(organizationId, projectId, owner.get("accessToken"))
                .getBody().get("id").toString();

        ResponseEntity<Map> page0 = restTemplate.exchange(
                issueUrl(organizationId, projectId) + "?page=0&size=2",
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                Map.class);
        assertThat(page0.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page0.getBody()).isNotNull();
        assertThat(page0.getBody().get("totalElements")).isEqualTo(3);
        assertThat(page0.getBody().get("totalPages")).isEqualTo(2);
        assertThat(page0.getBody().get("number")).isEqualTo(0);
        assertThat(page0.getBody().get("size")).isEqualTo(2);
        List<Map> page0Content = (List<Map>) page0.getBody().get("content");
        assertThat(page0Content).hasSize(2);

        ResponseEntity<Map> page1 = restTemplate.exchange(
                issueUrl(organizationId, projectId) + "?page=1&size=2",
                HttpMethod.GET,
                new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                Map.class);
        assertThat(page1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page1.getBody()).isNotNull();
        List<Map> page1Content = (List<Map>) page1.getBody().get("content");
        assertThat(page1Content).hasSize(1);

        List<String> allIds = new java.util.ArrayList<>();
        page0Content.forEach(item -> allIds.add(item.get("id").toString()));
        page1Content.forEach(item -> allIds.add(item.get("id").toString()));
        assertThat(allIds).containsExactlyInAnyOrder(first, second, third);

        for (String query : List.of("?page=-1&size=10", "?page=0&size=0", "?page=0&size=51")) {
            ResponseEntity<Map> invalid = restTemplate.exchange(
                    issueUrl(organizationId, projectId) + query,
                    HttpMethod.GET,
                    new HttpEntity<>(createAuthHeaders(owner.get("accessToken"))),
                    Map.class);
            assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
    }

}
