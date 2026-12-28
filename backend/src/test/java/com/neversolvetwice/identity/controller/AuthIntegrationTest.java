package com.neversolvetwice.identity.controller;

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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.assertj.core.api.InstanceOfAssertFactories;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuthIntegrationTest {

        @Container
        static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
                        DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                                        .asCompatibleSubstituteFor("postgres"))
                        .withDatabaseName("never_solve_it_twice_test")
                        .withUsername("nst_app")
                        .withPassword("test-password");

        @DynamicPropertySource
        static void configureProperties(DynamicPropertyRegistry registry) {
                registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
                registry.add("spring.datasource.username", POSTGRES::getUsername);
                registry.add("spring.datasource.password", POSTGRES::getPassword);

                // Test-only Base64-encoded 32-byte signing key.
                registry.add(
                                "security.jwt.secret",
                                () -> "MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDE=");
        }

        @Autowired
        private TestRestTemplate restTemplate;
        @Autowired
        private JdbcTemplate jdbcTemplate;
        @Autowired
        private ObjectMapper objectMapper;

        private ResponseEntity<Map> addOrganizationMember(
                        String organizationId,
                        String accessToken,
                        String email) {

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(accessToken);
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, String>> request = new HttpEntity<>(
                                Map.of("email", email),
                                headers);

                return restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/members",
                                HttpMethod.POST,
                                request,
                                Map.class);
        }

        private String getUserEmail(String userId) {
                return jdbcTemplate.queryForObject(
                                "SELECT email FROM users WHERE id = ?",
                                String.class,
                                UUID.fromString(userId));
        }

        private ResponseEntity<String> getOrganizationMembers(
                        String organizationId,
                        String accessToken) {

                HttpHeaders headers = new HttpHeaders();

                if (accessToken != null) {
                        headers.setBearerAuth(accessToken);
                }

                HttpEntity<Void> request = new HttpEntity<>(headers);

                return restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/members",
                                HttpMethod.GET,
                                request,
                                String.class);
        }

        @Test
        void shouldCompleteRegistrationLoginRefreshAndLogoutFlow() {
                String email = "integration-" + UUID.randomUUID() + "@example.com";
                String password = "StrongPassword123!";

                // 1. Register a new user.
                ResponseEntity<Map> registrationResponse = restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                Map.of(
                                                "email", email,
                                                "password", password,
                                                "displayName", "Integration Test User"),
                                Map.class);

                assertThat(registrationResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);

                // 2. Log in.
                ResponseEntity<Map> loginResponse = restTemplate.postForEntity(
                                "/api/v1/auth/login",
                                Map.of(
                                                "email", email,
                                                "password", password),
                                Map.class);

                assertThat(loginResponse.getStatusCode())
                                .isEqualTo(HttpStatus.OK);
                assertThat(loginResponse.getBody()).isNotNull();

                String accessToken = (String) loginResponse.getBody().get("accessToken");

                String originalRefreshToken = (String) loginResponse.getBody().get("refreshToken");

                assertThat(accessToken).isNotBlank();
                assertThat(originalRefreshToken).isNotBlank();

                // 3. Access a protected endpoint using the access token.
                HttpHeaders authHeaders = new HttpHeaders();
                authHeaders.setBearerAuth(accessToken);

                ResponseEntity<Map> meResponse = restTemplate.exchange(
                                "/api/v1/auth/me",
                                HttpMethod.GET,
                                new HttpEntity<>(authHeaders),
                                Map.class);

                assertThat(meResponse.getStatusCode())
                                .isEqualTo(HttpStatus.OK);

                // 4. Rotate the refresh token.
                ResponseEntity<Map> refreshResponse = restTemplate.postForEntity(
                                "/api/v1/auth/refresh",
                                Map.of("refreshToken", originalRefreshToken),
                                Map.class);

                assertThat(refreshResponse.getStatusCode())
                                .isEqualTo(HttpStatus.OK);
                assertThat(refreshResponse.getBody()).isNotNull();

                String replacementRefreshToken = (String) refreshResponse.getBody().get("refreshToken");

                assertThat(replacementRefreshToken)
                                .isNotBlank()
                                .isNotEqualTo(originalRefreshToken);

                // 5. Log out using the replacement refresh token.
                ResponseEntity<Void> logoutResponse = restTemplate.postForEntity(
                                "/api/v1/auth/logout",
                                Map.of("refreshToken", replacementRefreshToken),
                                Void.class);

                assertThat(logoutResponse.getStatusCode())
                                .isEqualTo(HttpStatus.NO_CONTENT);

                // 6. The logged-out refresh token must no longer work.
                ResponseEntity<Map> refreshAfterLogout = restTemplate.postForEntity(
                                "/api/v1/auth/refresh",
                                Map.of("refreshToken", replacementRefreshToken),
                                Map.class);

                assertThat(refreshAfterLogout.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        void shouldRevokeTokenFamilyWhenOldRefreshTokenIsReused() {
                Map<String, String> tokens = registerAndLogin();

                String originalRefreshToken = tokens.get("refreshToken");

                // 1. Rotate the original token and obtain its replacement.
                ResponseEntity<Map> firstRefreshResponse = restTemplate.postForEntity(
                                "/api/v1/auth/refresh",
                                Map.of("refreshToken", originalRefreshToken),
                                Map.class);

                assertThat(firstRefreshResponse.getStatusCode())
                                .isEqualTo(HttpStatus.OK);
                assertThat(firstRefreshResponse.getBody()).isNotNull();

                String replacementRefreshToken = (String) firstRefreshResponse.getBody().get("refreshToken");

                // 2. Reuse the already-consumed original token.
                ResponseEntity<Map> reuseResponse = restTemplate.postForEntity(
                                "/api/v1/auth/refresh",
                                Map.of("refreshToken", originalRefreshToken),
                                Map.class);

                assertThat(reuseResponse.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED);

                // 3. Reuse detection must revoke the replacement token too.
                ResponseEntity<Map> replacementResponse = restTemplate.postForEntity(
                                "/api/v1/auth/refresh",
                                Map.of("refreshToken", replacementRefreshToken),
                                Map.class);

                assertThat(replacementResponse.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        void shouldCreateOrganizationAndAssignCreatorAsOwner() {
                Map<String, String> user = registerAndLogin();

                String slug = "integration-org-" + UUID.randomUUID();

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(user.get("accessToken"));
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, String>> request = new HttpEntity<>(
                                Map.of(
                                                "name", "Integration Test Organization",
                                                "slug", slug),
                                headers);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations",
                                HttpMethod.POST,
                                request,
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                String organizationId = response.getBody().get("id").toString();

                assertThat(response.getBody().get("name"))
                                .isEqualTo("Integration Test Organization");
                assertThat(response.getBody().get("slug"))
                                .isEqualTo(slug);
                assertThat(response.getBody().get("createdBy"))
                                .isEqualTo(user.get("userId"));

                Integer organizationCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM organizations
                                                WHERE id = ?
                                                AND slug = ?
                                                """,
                                Integer.class,
                                UUID.fromString(organizationId),
                                slug);

                assertThat(organizationCount).isEqualTo(1);

                Integer ownerMembershipCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM organization_memberships
                                                WHERE organization_id = ?
                                                AND user_id = ?
                                                AND role = 'ORG_OWNER'
                                                """,
                                Integer.class,
                                UUID.fromString(organizationId),
                                UUID.fromString(user.get("userId")));

                assertThat(ownerMembershipCount).isEqualTo(1);
        }

        @Test
        void shouldReturn409WhenOrganizationSlugAlreadyExists() {
                Map<String, String> user = registerAndLogin();

                String slug = "duplicate-org-" + UUID.randomUUID();

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(user.get("accessToken"));
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, String>> request = new HttpEntity<>(
                                Map.of(
                                                "name", "First Organization",
                                                "slug", slug),
                                headers);

                ResponseEntity<Map> firstResponse = restTemplate.exchange(
                                "/api/v1/organizations",
                                HttpMethod.POST,
                                request,
                                Map.class);

                assertThat(firstResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);

                HttpEntity<Map<String, String>> duplicateRequest = new HttpEntity<>(
                                Map.of(
                                                "name", "Second Organization",
                                                "slug", slug),
                                headers);

                ResponseEntity<Map> secondResponse = restTemplate.exchange(
                                "/api/v1/organizations",
                                HttpMethod.POST,
                                duplicateRequest,
                                Map.class);

                assertThat(secondResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CONFLICT);

                assertThat(secondResponse.getBody()).isNotNull();
                assertThat(secondResponse.getBody().get("code")).isEqualTo("CONFLICT");
        }

        @Test
        void shouldReturn400ForInvalidOrganizationSlug() {
                Map<String, String> user = registerAndLogin();

                String expectedCorrelationId = "invalid-org-slug-123";

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(user.get("accessToken"));
                headers.setContentType(MediaType.APPLICATION_JSON);
                headers.set("X-Correlation-ID", expectedCorrelationId);

                HttpEntity<Map<String, String>> request = new HttpEntity<>(
                                Map.of(
                                                "name", "Invalid Slug Organization",
                                                "slug", "Invalid Organization Slug"),
                                headers);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations",
                                HttpMethod.POST,
                                request,
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.BAD_REQUEST);

                assertThat(response.getHeaders().getFirst("X-Correlation-ID"))
                                .isEqualTo(expectedCorrelationId);

                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody())
                                .containsKeys("code", "message", "correlationId", "fieldErrors");

                assertThat(response.getBody().get("code"))
                                .isEqualTo("BAD_REQUEST");

                assertThat(response.getBody().get("message"))
                                .isEqualTo("Request validation failed.");

                assertThat(response.getBody().get("correlationId"))
                                .isEqualTo(expectedCorrelationId);

                assertThat(response.getBody().get("fieldErrors"))
                                .asInstanceOf(InstanceOfAssertFactories.MAP)
                                .containsKey("slug");

                assertThat(response.getBody())
                                .doesNotContainKeys("timestamp", "status", "error", "path", "validationErrors");
        }

        @Test
        void shouldReturn401WhenCreatingOrganizationWithoutAuthentication() {
                ResponseEntity<Map> response = restTemplate.postForEntity(
                                "/api/v1/organizations",
                                Map.of(
                                                "name", "Unauthorized Organization",
                                                "slug", "unauthorized-org-" + UUID.randomUUID()),
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED);

                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("UNAUTHORIZED");
        }

        private Map<String, String> registerAndLogin() {
                String email = "integration-" + UUID.randomUUID() + "@example.com";
                String password = "StrongPassword123!";

                ResponseEntity<Map> registrationResponse = restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                Map.of(
                                                "email", email,
                                                "password", password,
                                                "displayName", "Integration Test User"),
                                Map.class);

                assertThat(registrationResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);
                assertThat(registrationResponse.getBody()).isNotNull();

                String userId = registrationResponse.getBody().get("id").toString();

                ResponseEntity<Map> loginResponse = restTemplate.postForEntity(
                                "/api/v1/auth/login",
                                Map.of(
                                                "email", email,
                                                "password", password),
                                Map.class);

                assertThat(loginResponse.getStatusCode())
                                .isEqualTo(HttpStatus.OK);
                assertThat(loginResponse.getBody()).isNotNull();

                return Map.of(
                                "userId", userId,
                                "accessToken", (String) loginResponse.getBody().get("accessToken"),
                                "refreshToken", (String) loginResponse.getBody().get("refreshToken"));
        }

        @Test
        void shouldReturnStructured401WhenAccessTokenIsMissing() {

                String expectedCorrelationId = "auth-test-correlation-123";

                HttpHeaders headers = new HttpHeaders();
                headers.set("X-Correlation-ID", expectedCorrelationId);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/auth/me",
                                HttpMethod.GET,
                                new HttpEntity<>(headers),
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED);

                // Verify the correlation ID is returned as an HTTP header.
                assertThat(response.getHeaders().getFirst("X-Correlation-ID"))
                                .isEqualTo(expectedCorrelationId);

                // Verify the structured error response.
                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody())
                                .containsKeys("code", "message", "correlationId");

                assertThat(response.getBody().get("code"))
                                .isEqualTo("UNAUTHORIZED");

                assertThat(response.getBody().get("message"))
                                .isEqualTo("Authentication is required or the access token is invalid.");

                assertThat(response.getBody().get("correlationId"))
                                .isEqualTo(expectedCorrelationId);

                assertThat(response.getBody())
                                .doesNotContainKeys("timestamp", "status", "error", "path", "validationErrors");
        }

        @Test
        void shouldReturnStructured401WhenAccessTokenIsInvalid() {

                String expectedCorrelationId = "auth-invalid-token-123";

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth("invalid-access-token");
                headers.set("X-Correlation-ID", expectedCorrelationId);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/auth/me",
                                HttpMethod.GET,
                                new HttpEntity<>(headers),
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED);

                assertThat(response.getHeaders().getFirst("X-Correlation-ID"))
                                .isEqualTo(expectedCorrelationId);

                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody())
                                .containsKeys("code", "message", "correlationId");

                assertThat(response.getBody().get("code"))
                                .isEqualTo("UNAUTHORIZED");

                assertThat(response.getBody().get("message"))
                                .isEqualTo("Authentication is required or the access token is invalid.");

                assertThat(response.getBody().get("correlationId"))
                                .isEqualTo(expectedCorrelationId);

                assertThat(response.getBody())
                                .doesNotContainKeys("timestamp", "status", "error", "path", "validationErrors");
        }

        @Test
        void shouldReturn409WhenRegisteringWithExistingEmail() {

                String email = "duplicate-" + UUID.randomUUID() + "@example.com";

                Map<String, String> registration = Map.of(
                                "email", email,
                                "password", "StrongPassword123!",
                                "displayName", "Duplicate Test");

                ResponseEntity<Map> firstResponse = restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                registration,
                                Map.class);

                assertThat(firstResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);

                ResponseEntity<Map> secondResponse = restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                registration,
                                Map.class);

                assertThat(secondResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CONFLICT);

                assertThat(secondResponse.getBody()).isNotNull();
                assertThat(secondResponse.getBody().get("code")).isEqualTo("CONFLICT");
        }

        @Test
        void shouldReturn400ForInvalidEmail() {

                ResponseEntity<Map> response = restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                Map.of(
                                                "email", "not-an-email",
                                                "password", "StrongPassword123!",
                                                "displayName", "Invalid Email"),
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.BAD_REQUEST);

                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("BAD_REQUEST");
                assertThat(response.getBody().get("fieldErrors"))
                                .asInstanceOf(InstanceOfAssertFactories.MAP)
                                .containsKey("email");
        }

        @Test
        void shouldReturn400ForShortPassword() {

                ResponseEntity<Map> response = restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                Map.of(
                                                "email", "short-" + UUID.randomUUID() + "@example.com",
                                                "password", "short",
                                                "displayName", "Short Password"),
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.BAD_REQUEST);

                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("fieldErrors"))
                                .asInstanceOf(InstanceOfAssertFactories.MAP)
                                .containsKey("password");
        }

        @Test
        void shouldReturnSame401ForIncorrectPasswordAndUnknownEmail() {

                String email = "login-" + UUID.randomUUID() + "@example.com";

                restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                Map.of(
                                                "email", email,
                                                "password", "StrongPassword123!",
                                                "displayName", "Login Test"),
                                Map.class);

                ResponseEntity<Map> incorrectPasswordResponse = restTemplate.postForEntity(
                                "/api/v1/auth/login",
                                Map.of(
                                                "email", email,
                                                "password", "WrongPassword123!"),
                                Map.class);

                ResponseEntity<Map> unknownEmailResponse = restTemplate.postForEntity(
                                "/api/v1/auth/login",
                                Map.of(
                                                "email", "unknown-" + UUID.randomUUID() + "@example.com",
                                                "password", "StrongPassword123!"),
                                Map.class);

                assertThat(incorrectPasswordResponse.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED);

                assertThat(unknownEmailResponse.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED);

                assertThat(incorrectPasswordResponse.getBody()).isNotNull();
                assertThat(unknownEmailResponse.getBody()).isNotNull();

                assertThat(incorrectPasswordResponse.getBody().get("message"))
                                .isEqualTo(unknownEmailResponse.getBody().get("message"));

                assertThat(incorrectPasswordResponse.getBody().get("message"))
                                .isEqualTo("Invalid email or password.");
        }

        @Test
        void shouldNormalizeEmailDuringRegistrationAndLogin() {

                String email = "Normalize-" + UUID.randomUUID() + "@Example.com";
                String normalizedEmail = email.toLowerCase(java.util.Locale.ROOT);

                ResponseEntity<Map> registrationResponse = restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                Map.of(
                                                "email", email,
                                                "password", "StrongPassword123!",
                                                "displayName", "Normalization Test"),
                                Map.class);

                assertThat(registrationResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);

                assertThat(registrationResponse.getBody()).isNotNull();
                assertThat(registrationResponse.getBody().get("email"))
                                .isEqualTo(normalizedEmail);

                ResponseEntity<Map> loginResponse = restTemplate.postForEntity(
                                "/api/v1/auth/login",
                                Map.of(
                                                "email", email,
                                                "password", "StrongPassword123!"),
                                Map.class);

                assertThat(loginResponse.getStatusCode())
                                .isEqualTo(HttpStatus.OK);
        }

        @Test
        void shouldReturn429AfterFiveFailedLoginAttempts() {

                String email = "throttle-" + UUID.randomUUID() + "@example.com";

                Map<String, String> loginRequest = Map.of(
                                "email", email,
                                "password", "WrongPassword123!");

                // The first five failed attempts should return 401.
                for (int i = 0; i < 5; i++) {

                        ResponseEntity<Map> response = restTemplate.postForEntity(
                                        "/api/v1/auth/login",
                                        loginRequest,
                                        Map.class);

                        assertThat(response.getStatusCode())
                                        .as("Failed login attempt %s should return 401", i + 1)
                                        .isEqualTo(HttpStatus.UNAUTHORIZED);
                }

                // The sixth attempt should be rate-limited.
                ResponseEntity<Map> blockedResponse = restTemplate.postForEntity(
                                "/api/v1/auth/login",
                                loginRequest,
                                Map.class);

                assertThat(blockedResponse.getStatusCode())
                                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

                assertThat(blockedResponse.getBody()).isNotNull();

                assertThat(blockedResponse.getBody().get("code")).isEqualTo("TOO_MANY_REQUESTS");

                assertThat(blockedResponse.getBody().get("code")).isEqualTo("TOO_MANY_REQUESTS");

        }

        private String createOrganization(Map<String, String> user) {
                String slug = "test-org-" + UUID.randomUUID();

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(user.get("accessToken"));
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, String>> request = new HttpEntity<>(
                                Map.of(
                                                "name", "Test Organization",
                                                "slug", slug),
                                headers);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations",
                                HttpMethod.POST,
                                request,
                                Map.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                return response.getBody().get("id").toString();
        }

        private ResponseEntity<Map> createProject(
                        String organizationId,
                        String accessToken,
                        String name,
                        String slug) {

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(accessToken);
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, String>> request = new HttpEntity<>(
                                Map.of(
                                                "name", name,
                                                "slug", slug,
                                                "description", "Integration test project"),
                                headers);

                return restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/projects",
                                HttpMethod.POST,
                                request,
                                Map.class);
        }

        @Test
        void shouldCreateProjectAndAssignCreatorAsMaintainer() {
                Map<String, String> owner = registerAndLogin();
                String organizationId = createOrganization(owner);

                String slug = "payment-service-" + UUID.randomUUID();

                ResponseEntity<Map> response = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Payment Service",
                                slug);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                String projectId = response.getBody().get("id").toString();

                assertThat(response.getBody().get("organizationId"))
                                .isEqualTo(organizationId);
                assertThat(response.getBody().get("name"))
                                .isEqualTo("Payment Service");
                assertThat(response.getBody().get("slug"))
                                .isEqualTo(slug);
                assertThat(response.getBody().get("createdBy"))
                                .isEqualTo(owner.get("userId"));
                assertThat(response.getBody().get("status"))
                                .isEqualTo("ACTIVE");

                Integer projectCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM projects
                                                WHERE id = ?
                                                AND organization_id = ?
                                                AND slug = ?
                                                """,
                                Integer.class,
                                UUID.fromString(projectId),
                                UUID.fromString(organizationId),
                                slug);

                assertThat(projectCount).isEqualTo(1);

                Integer maintainerCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM project_memberships
                                                WHERE project_id = ?
                                                AND user_id = ?
                                                AND role = 'PROJECT_MAINTAINER'
                                                AND can_review = TRUE
                                                """,
                                Integer.class,
                                UUID.fromString(projectId),
                                UUID.fromString(owner.get("userId")));

                assertThat(maintainerCount).isEqualTo(1);
        }

        @Test
        void shouldReturn409WhenProjectSlugAlreadyExistsWithinOrganization() {
                Map<String, String> owner = registerAndLogin();
                String organizationId = createOrganization(owner);

                String slug = "duplicate-project-" + UUID.randomUUID();

                ResponseEntity<Map> firstResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "First Project",
                                slug);

                assertThat(firstResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);

                ResponseEntity<Map> secondResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Second Project",
                                slug);

                assertThat(secondResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CONFLICT);

                assertThat(secondResponse.getBody()).isNotNull();
                assertThat(secondResponse.getBody().get("code")).isEqualTo("CONFLICT");
        }

        @Test
        void shouldReturn403WhenNonMemberTriesToCreateProject() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> nonMember = registerAndLogin();

                String organizationId = createOrganization(owner);

                ResponseEntity<Map> response = createProject(
                                organizationId,
                                nonMember.get("accessToken"),
                                "Unauthorized Project",
                                "unauthorized-project-" + UUID.randomUUID());

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.FORBIDDEN);

                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("FORBIDDEN");
        }

        @Test
        void shouldReturn403WhenOrdinaryOrganizationMemberTriesToCreateProject() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> member = registerAndLogin();

                String organizationId = createOrganization(owner);
                jdbcTemplate.update(
                                """
                                                INSERT INTO organization_memberships (
                                                    id,
                                                    organization_id,
                                                    user_id,
                                                    role,
                                                    created_at
                                                )
                                                VALUES (?, ?, ?, 'ORG_MEMBER', CURRENT_TIMESTAMP)
                                                """,
                                UUID.randomUUID(),
                                UUID.fromString(organizationId),
                                UUID.fromString(member.get("userId")));
                ResponseEntity<Map> response = createProject(
                                organizationId,
                                member.get("accessToken"),
                                "Member Created Project",
                                "member-project-" + UUID.randomUUID());

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.FORBIDDEN);

                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("FORBIDDEN");
        }

        private ResponseEntity<List> getProjects(
                        String organizationId,
                        String accessToken) {

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(accessToken);

                return restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/projects",
                                HttpMethod.GET,
                                new HttpEntity<>(headers),
                                List.class);
        }

        @Test
        void shouldReturnProjectsWithCreatorRoleAndReviewPermission() {
                Map<String, String> owner = registerAndLogin();
                String organizationId = createOrganization(owner);

                createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Payment Service",
                                "payment-service-" + UUID.randomUUID());

                ResponseEntity<List> response = getProjects(
                                organizationId,
                                owner.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).hasSize(1);

                Map project = (Map) response.getBody().get(0);

                assertThat(project.get("name")).isEqualTo("Payment Service");
                assertThat(project.get("organizationId")).isEqualTo(organizationId);
                assertThat(project.get("role")).isEqualTo("PROJECT_MAINTAINER");
                assertThat(project.get("canReview")).isEqualTo(true);
                assertThat(project.get("status")).isEqualTo("ACTIVE");
        }

        @Test
        void shouldReturnOnlyProjectsWhereUserHasMembership() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> member = registerAndLogin();

                String organizationId = createOrganization(owner);

                createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Payment Service",
                                "payment-" + UUID.randomUUID());

                jdbcTemplate.update(
                                """
                                                INSERT INTO organization_memberships (
                                                    id, organization_id, user_id, role, created_at
                                                )
                                                VALUES (?, ?, ?, 'ORG_MEMBER', CURRENT_TIMESTAMP)
                                                """,
                                UUID.randomUUID(),
                                UUID.fromString(organizationId),
                                UUID.fromString(member.get("userId")));

                ResponseEntity<List> response = getProjects(
                                organizationId,
                                member.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isEmpty();
        }

        private HttpHeaders createAuthHeaders(String accessToken) {
                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(accessToken);
                return headers;
        }

        @Test
        void shouldReturn403WhenNonOrganizationMemberListsProjects() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> outsider = registerAndLogin();

                String organizationId = createOrganization(owner);

                createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Payment Service",
                                "payment-" + UUID.randomUUID());

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/projects",
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(outsider.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("FORBIDDEN");
        }

        @Test
        void shouldReturnEmptyListWhenOrganizationHasNoProjects() {
                Map<String, String> owner = registerAndLogin();
                String organizationId = createOrganization(owner);

                ResponseEntity<List> response = getProjects(
                                organizationId,
                                owner.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isEmpty();
        }

        @Test
        void shouldReturn401WhenListingProjectsWithoutAuthentication() {
                Map<String, String> owner = registerAndLogin();
                String organizationId = createOrganization(owner);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/projects",
                                HttpMethod.GET,
                                HttpEntity.EMPTY,
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("UNAUTHORIZED");
        }

        private void addOrganizationMembership(
                        String organizationId,
                        Map<String, String> user,
                        String role) {

                jdbcTemplate.update(
                                """
                                                INSERT INTO organization_memberships (
                                                    id, organization_id, user_id, role, created_at
                                                )
                                                VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)
                                                """,
                                UUID.randomUUID(),
                                UUID.fromString(organizationId),
                                UUID.fromString(user.get("userId")),
                                role);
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

        private ResponseEntity<Map> addProjectMember(
                        String organizationId,
                        String projectId,
                        String accessToken,
                        String email,
                        String role,
                        boolean canReview) {

                HttpHeaders headers = createAuthHeaders(accessToken);
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, Object>> request = new HttpEntity<>(
                                Map.of(
                                                "email", email,
                                                "role", role,
                                                "canReview", canReview),
                                headers);

                return restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId
                                                + "/projects/" + projectId + "/members",
                                HttpMethod.POST,
                                request,
                                Map.class);
        }

        @Test
        void shouldAllowOrganizationOwnerToAddProjectContributor() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Payment Service",
                                "payment-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = addProjectMember(
                                organizationId,
                                projectId,
                                owner.get("accessToken"),
                                " " + getEmailForUser(target.get("userId")) + " ",
                                "PROJECT_CONTRIBUTOR",
                                false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                assertThat(response.getBody().get("userId"))
                                .isEqualTo(target.get("userId"));
                assertThat(response.getBody().get("role"))
                                .isEqualTo("PROJECT_CONTRIBUTOR");
                assertThat(response.getBody().get("canReview"))
                                .isEqualTo(false);

                Integer membershipCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM project_memberships
                                                WHERE project_id = ?
                                                AND user_id = ?
                                                AND role = 'PROJECT_CONTRIBUTOR'
                                                AND can_review = FALSE
                                                """,
                                Integer.class,
                                UUID.fromString(projectId),
                                UUID.fromString(target.get("userId")));

                assertThat(membershipCount).isEqualTo(1);
        }

        private String getEmailForUser(String userId) {
                return jdbcTemplate.queryForObject(
                                "SELECT email FROM users WHERE id = ?",
                                String.class,
                                UUID.fromString(userId));
        }

        @Test
        void shouldAllowOrganizationAdminToGrantReviewerPermission() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> admin = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, admin, "ORG_ADMIN");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Review Service",
                                "review-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = addProjectMember(
                                organizationId,
                                projectId,
                                admin.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR",
                                true);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("canReview")).isEqualTo(true);
        }

        @Test
        void shouldAllowProjectMaintainerToAddContributor() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> maintainer = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, maintainer, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Maintainer Service",
                                "maintainer-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMembership(
                                projectId,
                                maintainer,
                                "PROJECT_MAINTAINER",
                                false);

                ResponseEntity<Map> response = addProjectMember(
                                organizationId,
                                projectId,
                                maintainer.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR",
                                false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("role"))
                                .isEqualTo("PROJECT_CONTRIBUTOR");
        }

        @Test
        void shouldForbidProjectMaintainerFromGrantingReviewerPermission() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> maintainer = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, maintainer, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Restricted Service",
                                "restricted-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMembership(
                                projectId,
                                maintainer,
                                "PROJECT_MAINTAINER",
                                false);

                ResponseEntity<Map> response = addProjectMember(
                                organizationId,
                                projectId,
                                maintainer.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR",
                                true);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("FORBIDDEN");
        }

        @Test
        void shouldForbidOrdinaryOrganizationMemberFromAddingProjectMembers() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> member = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, member, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Access Control Service",
                                "access-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = addProjectMember(
                                organizationId,
                                projectId,
                                member.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR",
                                false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("FORBIDDEN");
        }

        @Test
        void shouldReturn409WhenAddingDuplicateProjectMember() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Duplicate Test",
                                "duplicate-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> firstResponse = addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                assertThat(firstResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

                ResponseEntity<Map> secondResponse = addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                assertThat(secondResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        @Test
        void shouldReturn409WhenTargetUserIsNotOrganizationMember() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> outsider = registerAndLogin();

                String organizationId = createOrganization(owner);

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Organization Boundary",
                                "boundary-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(outsider.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("CONFLICT");

                Integer membershipCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM project_memberships
                                                WHERE project_id = ? AND user_id = ?
                                                """,
                                Integer.class,
                                UUID.fromString(projectId),
                                UUID.fromString(outsider.get("userId")));

                assertThat(membershipCount).isZero();
        }

        @Test
        void shouldReturn409WhenAddingDisabledUser() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                jdbcTemplate.update(
                                "UPDATE users SET status = 'DISABLED' WHERE id = ?",
                                UUID.fromString(target.get("userId")));

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Disabled User Test",
                                "disabled-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("CONFLICT");
        }

        @Test
        void shouldReturn409WhenAddingMemberToArchivedProject() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Archived Project",
                                "archived-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                jdbcTemplate.update(
                                "UPDATE projects SET status = 'ARCHIVED' WHERE id = ?",
                                UUID.fromString(projectId));

                ResponseEntity<Map> response = addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("CONFLICT");
        }

        @Test
        void shouldReturn404WhenProjectBelongsToAnotherOrganization() {
                Map<String, String> firstOwner = registerAndLogin();
                Map<String, String> secondOwner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String firstOrganizationId = createOrganization(firstOwner);
                String secondOrganizationId = createOrganization(secondOwner);

                addOrganizationMembership(firstOrganizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                secondOrganizationId,
                                secondOwner.get("accessToken"),
                                "Other Organization Project",
                                "other-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = addProjectMember(
                                firstOrganizationId, projectId, firstOwner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("NOT_FOUND");
        }

        @Test
        void shouldReturn403WhenNonOrganizationUserAddsProjectMember() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> outsider = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Caller Authorization",
                                "caller-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = addProjectMember(
                                organizationId, projectId, outsider.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("FORBIDDEN");
        }

        @Test
        void shouldReturn401WhenAddingProjectMemberWithoutAuthentication() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Unauthenticated Test",
                                "unauth-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, Object>> request = new HttpEntity<>(
                                Map.of(
                                                "email", getEmailForUser(target.get("userId")),
                                                "role", "PROJECT_CONTRIBUTOR",
                                                "canReview", false),
                                headers);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId
                                                + "/projects/" + projectId + "/members",
                                HttpMethod.POST,
                                request,
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        void shouldReturn400WhenAddingViewerWithReviewPermission() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Viewer Validation",
                                "viewer-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_VIEWER", true);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("code")).isEqualTo("BAD_REQUEST");

                Integer membershipCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM project_memberships
                                                WHERE project_id = ? AND user_id = ?
                                                """,
                                Integer.class,
                                UUID.fromString(projectId),
                                UUID.fromString(target.get("userId")));

                assertThat(membershipCount).isZero();
        }

        private ResponseEntity<List> getProjectMembers(
                        String organizationId,
                        String projectId,
                        String accessToken) {

                return restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId
                                                + "/projects/" + projectId + "/members",
                                HttpMethod.GET,
                                new HttpEntity<>(createAuthHeaders(accessToken)),
                                List.class);
        }

        private ResponseEntity<Map> getProjectMembersError(
                        String organizationId,
                        String projectId,
                        String accessToken) {

                HttpEntity<?> request = accessToken == null
                                ? HttpEntity.EMPTY
                                : new HttpEntity<>(createAuthHeaders(accessToken));

                return restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId
                                                + "/projects/" + projectId + "/members",
                                HttpMethod.GET,
                                request,
                                Map.class);
        }

        @Test
        void shouldAllowProjectMemberToListProjectMembers() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> contributor = registerAndLogin();
                Map<String, String> viewer = registerAndLogin();

                String organizationId = createOrganization(owner);

                addOrganizationMembership(organizationId, contributor, "ORG_MEMBER");
                addOrganizationMembership(organizationId, viewer, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Member Listing",
                                "listing-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(contributor.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(viewer.get("userId")),
                                "PROJECT_VIEWER", false);

                ResponseEntity<List> response = getProjectMembers(
                                organizationId, projectId, contributor.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).hasSize(3);

                List<Map<String, Object>> members = response.getBody();

                assertThat(members)
                                .extracting(member -> member.get("email"))
                                .containsExactlyInAnyOrder(
                                                getEmailForUser(owner.get("userId")),
                                                getEmailForUser(contributor.get("userId")),
                                                getEmailForUser(viewer.get("userId")));

                assertThat(members)
                                .extracting(member -> member.get("role"))
                                .containsExactlyInAnyOrder(
                                                "PROJECT_MAINTAINER",
                                                "PROJECT_CONTRIBUTOR",
                                                "PROJECT_VIEWER");
        }

        @Test
        void shouldIncludeReviewerPermissionWhenListingProjectMembers() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> reviewer = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, reviewer, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Reviewer Listing",
                                "reviewer-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(reviewer.get("userId")),
                                "PROJECT_CONTRIBUTOR", true);

                ResponseEntity<List> response = getProjectMembers(
                                organizationId, projectId, reviewer.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

                List<Map<String, Object>> members = response.getBody();

                Map<String, Object> reviewerMember = members.stream()
                                .filter(member -> reviewer.get("userId").equals(member.get("userId")))
                                .findFirst()
                                .orElseThrow();

                assertThat(reviewerMember.get("canReview")).isEqualTo(true);
        }

        @Test
        void shouldForbidOrganizationMemberWithoutProjectMembershipFromListingMembers() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> organizationMember = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, organizationMember, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Membership Boundary",
                                "membership-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = getProjectMembersError(
                                organizationId, projectId, organizationMember.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldForbidNonOrganizationUserFromListingProjectMembers() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> outsider = registerAndLogin();

                String organizationId = createOrganization(owner);

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Organization Isolation",
                                "isolation-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = getProjectMembersError(
                                organizationId, projectId, outsider.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldReturn404WhenListingMembersOfProjectFromAnotherOrganization() {
                Map<String, String> firstOwner = registerAndLogin();
                Map<String, String> secondOwner = registerAndLogin();

                String firstOrganizationId = createOrganization(firstOwner);
                String secondOrganizationId = createOrganization(secondOwner);

                ResponseEntity<Map> projectResponse = createProject(
                                secondOrganizationId,
                                secondOwner.get("accessToken"),
                                "Other Organization",
                                "other-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = getProjectMembersError(
                                firstOrganizationId,
                                projectId,
                                firstOwner.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        @Test
        void shouldReturn401WhenListingProjectMembersWithoutAuthentication() {
                Map<String, String> owner = registerAndLogin();

                String organizationId = createOrganization(owner);

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId,
                                owner.get("accessToken"),
                                "Unauthenticated Listing",
                                "unauth-list-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = getProjectMembersError(
                                organizationId, projectId, null);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        private ResponseEntity<Map> updateProjectMember(
                        String organizationId,
                        String projectId,
                        String userId,
                        String accessToken,
                        String role,
                        boolean canReview) {

                HttpHeaders headers = createAuthHeaders(accessToken);
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, Object>> request = new HttpEntity<>(
                                Map.of(
                                                "role", role,
                                                "canReview", canReview),
                                headers);

                return restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId
                                                + "/projects/" + projectId + "/members/" + userId,
                                HttpMethod.PATCH,
                                request,
                                Map.class);
        }

        @Test
        void shouldAllowOrganizationOwnerToUpdateProjectMemberRole() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Role Update", "role-update-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Map> response = updateProjectMember(
                                organizationId, projectId, target.get("userId"),
                                owner.get("accessToken"), "PROJECT_VIEWER", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody().get("role")).isEqualTo("PROJECT_VIEWER");
                assertThat(response.getBody().get("canReview")).isEqualTo(false);

                String storedRole = jdbcTemplate.queryForObject(
                                """
                                                SELECT role FROM project_memberships
                                                WHERE project_id = ? AND user_id = ?
                                                """,
                                String.class,
                                UUID.fromString(projectId),
                                UUID.fromString(target.get("userId")));

                assertThat(storedRole).isEqualTo("PROJECT_VIEWER");
        }

        @Test
        void shouldAllowOrganizationAdminToUpdateReviewerPermission() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> admin = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, admin, "ORG_ADMIN");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Admin Review", "admin-review-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMembership(
                                projectId, admin, "PROJECT_MAINTAINER", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Map> response = updateProjectMember(
                                organizationId, projectId, target.get("userId"),
                                admin.get("accessToken"), "PROJECT_CONTRIBUTOR", true);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody().get("canReview")).isEqualTo(true);
        }

        @Test
        void shouldAllowOrganizationAdminToRevokeReviewerPermissionWhileChangingRoleToViewer() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> admin = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, admin, "ORG_ADMIN");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Revoke Review and Demote", "revoke-review-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMembership(
                                projectId, admin, "PROJECT_MAINTAINER", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", true);

                ResponseEntity<Map> response = updateProjectMember(
                                organizationId, projectId, target.get("userId"),
                                admin.get("accessToken"), "PROJECT_VIEWER", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody().get("role")).isEqualTo("PROJECT_VIEWER");
                assertThat(response.getBody().get("canReview")).isEqualTo(false);

                String storedRole = jdbcTemplate.queryForObject(
                                """
                                                SELECT role FROM project_memberships
                                                WHERE project_id = ? AND user_id = ?
                                                """,
                                String.class,
                                UUID.fromString(projectId),
                                UUID.fromString(target.get("userId")));

                assertThat(storedRole).isEqualTo("PROJECT_VIEWER");
        }
        @Test
        void shouldAllowProjectMaintainerToUpdateOrdinaryMemberRole() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> maintainer = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, maintainer, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Maintainer Role", "maintainer-role-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMembership(
                                projectId, maintainer, "PROJECT_MAINTAINER", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Map> response = updateProjectMember(
                                organizationId, projectId, target.get("userId"),
                                maintainer.get("accessToken"), "PROJECT_VIEWER", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody().get("role")).isEqualTo("PROJECT_VIEWER");
        }

        @Test
        void shouldAllowProjectMaintainerToChangeRoleWhilePreservingTargetReviewerPermission() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> maintainer = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, maintainer, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Preserve Review Permission", "preserve-review-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMembership(projectId, maintainer, "PROJECT_MAINTAINER", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", true);

                ResponseEntity<Map> response = updateProjectMember(
                                organizationId, projectId, target.get("userId"),
                                maintainer.get("accessToken"), "PROJECT_MAINTAINER", true);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody().get("role")).isEqualTo("PROJECT_MAINTAINER");
                assertThat(response.getBody().get("canReview")).isEqualTo(true);
        }

        @Test
        void shouldForbidProjectMaintainerFromGrantingReviewPermissionDuringUpdate() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> maintainer = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, maintainer, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Review Restriction", "review-restrict-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMembership(projectId, maintainer, "PROJECT_MAINTAINER", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Map> response = updateProjectMember(
                                organizationId, projectId, target.get("userId"),
                                maintainer.get("accessToken"), "PROJECT_CONTRIBUTOR", true);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldPreventDemotingLastProjectMaintainer() {
                Map<String, String> owner = registerAndLogin();

                String organizationId = createOrganization(owner);

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Last Maintainer", "last-maintainer-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Map> response = updateProjectMember(
                                organizationId, projectId, owner.get("userId"),
                                owner.get("accessToken"), "PROJECT_CONTRIBUTOR", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

                Integer maintainerCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM project_memberships
                                                WHERE project_id = ? AND role = 'PROJECT_MAINTAINER'
                                                """,
                                Integer.class,
                                UUID.fromString(projectId));

                assertThat(maintainerCount).isEqualTo(1);
        }

        @Test
        void shouldReturn400WhenUpdatingViewerWithReviewPermission() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Viewer Review", "viewer-review-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_VIEWER", false);

                ResponseEntity<Map> response = updateProjectMember(
                                organizationId, projectId, target.get("userId"),
                                owner.get("accessToken"), "PROJECT_VIEWER", true);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }

        @Test
        void shouldForbidContributorFromUpdatingProjectMembers() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> contributor = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, contributor, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Contributor Restriction", "contributor-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(contributor.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Map> response = updateProjectMember(
                                organizationId, projectId, target.get("userId"),
                                contributor.get("accessToken"), "PROJECT_VIEWER", false);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        private ResponseEntity<Void> removeProjectMember(
                        String organizationId,
                        String projectId,
                        String userId,
                        String accessToken) {

                HttpEntity<?> request = accessToken == null
                                ? HttpEntity.EMPTY
                                : new HttpEntity<>(createAuthHeaders(accessToken));

                return restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId
                                                + "/projects/" + projectId + "/members/" + userId,
                                HttpMethod.DELETE,
                                request,
                                Void.class);
        }

        @Test
        void shouldAllowOrganizationOwnerToRemoveProjectContributor() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Owner Removal", "owner-removal-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Void> response = removeProjectMember(
                                organizationId, projectId, target.get("userId"),
                                owner.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

                Integer count = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*) FROM project_memberships
                                                WHERE project_id = ? AND user_id = ?
                                                """,
                                Integer.class,
                                UUID.fromString(projectId),
                                UUID.fromString(target.get("userId")));

                assertThat(count).isZero();
        }

        @Test
        void shouldAllowOrganizationAdminToRemoveProjectViewer() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> admin = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, admin, "ORG_ADMIN");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Admin Removal", "admin-removal-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                // The organization admin must also belong to the project.
                addProjectMembership(projectId, admin, "PROJECT_MAINTAINER", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_VIEWER", false);

                ResponseEntity<Void> response = removeProjectMember(
                                organizationId, projectId, target.get("userId"),
                                admin.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        }

        @Test
        void shouldAllowProjectMaintainerToRemoveContributor() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> maintainer = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, maintainer, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Maintainer Removal", "maintainer-removal-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMembership(projectId, maintainer, "PROJECT_MAINTAINER", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Void> response = removeProjectMember(
                                organizationId, projectId, target.get("userId"),
                                maintainer.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        }

        @Test
        void shouldForbidProjectMaintainerFromRemovingAnotherMaintainer() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> maintainer = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, maintainer, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Maintainer Protection", "maintainer-protection-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMembership(projectId, maintainer, "PROJECT_MAINTAINER", false);

                ResponseEntity<Void> response = removeProjectMember(
                                organizationId, projectId, owner.get("userId"),
                                maintainer.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

                Integer count = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*) FROM project_memberships
                                                WHERE project_id = ? AND role = 'PROJECT_MAINTAINER'
                                                """,
                                Integer.class,
                                UUID.fromString(projectId));

                assertThat(count).isEqualTo(2);
        }

        @Test
        void shouldPreventRemovingLastProjectMaintainer() {
                Map<String, String> owner = registerAndLogin();

                String organizationId = createOrganization(owner);

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Last Maintainer Removal", "last-removal-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                ResponseEntity<Void> response = removeProjectMember(
                                organizationId, projectId, owner.get("userId"),
                                owner.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

                Integer count = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*) FROM project_memberships
                                                WHERE project_id = ? AND role = 'PROJECT_MAINTAINER'
                                                """,
                                Integer.class,
                                UUID.fromString(projectId));

                assertThat(count).isEqualTo(1);
        }

        @Test
        void shouldForbidContributorFromRemovingProjectMembers() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> contributor = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, contributor, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Contributor Removal Restriction", "contributor-removal-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(contributor.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Void> response = removeProjectMember(
                                organizationId, projectId, target.get("userId"),
                                contributor.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldForbidOrganizationMemberWithoutProjectMembershipFromRemovingMembers() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> organizationMember = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, organizationMember, "ORG_MEMBER");
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Project Boundary Removal", "boundary-removal-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Void> response = removeProjectMember(
                                organizationId, projectId, target.get("userId"),
                                organizationMember.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldReturn409WhenRemovingMemberFromArchivedProject() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Archived Removal", "archived-removal-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                jdbcTemplate.update(
                                "UPDATE projects SET status = 'ARCHIVED' WHERE id = ?",
                                UUID.fromString(projectId));

                ResponseEntity<Void> response = removeProjectMember(
                                organizationId, projectId, target.get("userId"),
                                owner.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        @Test
        void shouldReturn401WhenRemovingProjectMemberWithoutAuthentication() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> projectResponse = createProject(
                                organizationId, owner.get("accessToken"),
                                "Unauthenticated Removal", "unauth-removal-" + UUID.randomUUID());

                String projectId = projectResponse.getBody().get("id").toString();

                addProjectMember(
                                organizationId, projectId, owner.get("accessToken"),
                                getEmailForUser(target.get("userId")),
                                "PROJECT_CONTRIBUTOR", false);

                ResponseEntity<Void> response = removeProjectMember(
                                organizationId, projectId, target.get("userId"), null);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        void shouldAllowOrganizationOwnerToAddActiveMember() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();
                String organizationId = createOrganization(owner);

                ResponseEntity<Map> response = addOrganizationMember(
                                organizationId,
                                owner.get("accessToken"),
                                "  " + getUserEmail(target.get("userId")) + "  ");

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("organizationId")).isEqualTo(organizationId);
                assertThat(response.getBody().get("userId")).isEqualTo(target.get("userId"));
                assertThat(response.getBody().get("role")).isEqualTo("ORG_MEMBER");

                Integer membershipCount = jdbcTemplate.queryForObject(
                                """
                                                SELECT COUNT(*)
                                                FROM organization_memberships
                                                WHERE organization_id = ?
                                                  AND user_id = ?
                                                  AND role = 'ORG_MEMBER'
                                                """,
                                Integer.class,
                                UUID.fromString(organizationId),
                                UUID.fromString(target.get("userId")));

                assertThat(membershipCount).isEqualTo(1);
        }

        @Test
        void shouldAllowOrganizationAdminToAddActiveMember() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> admin = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, admin, "ORG_ADMIN");

                ResponseEntity<Map> response = addOrganizationMember(
                                organizationId,
                                admin.get("accessToken"),
                                getUserEmail(target.get("userId")));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().get("role")).isEqualTo("ORG_MEMBER");
        }

        @Test
        void shouldReturn403WhenOrdinaryOrganizationMemberAddsMember() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> member = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, member, "ORG_MEMBER");

                ResponseEntity<Map> response = addOrganizationMember(
                                organizationId,
                                member.get("accessToken"),
                                getUserEmail(target.get("userId")));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldReturn403WhenNonMemberAddsOrganizationMember() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> outsider = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);

                ResponseEntity<Map> response = addOrganizationMember(
                                organizationId,
                                outsider.get("accessToken"),
                                getUserEmail(target.get("userId")));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldReturn409WhenAddingDuplicateOrganizationMember() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, target, "ORG_MEMBER");

                ResponseEntity<Map> response = addOrganizationMember(
                                organizationId,
                                owner.get("accessToken"),
                                getUserEmail(target.get("userId")));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        @Test
        void shouldReturn404WhenAddingUnknownUserToOrganization() {
                Map<String, String> owner = registerAndLogin();
                String organizationId = createOrganization(owner);

                ResponseEntity<Map> response = addOrganizationMember(
                                organizationId,
                                owner.get("accessToken"),
                                "missing-" + UUID.randomUUID() + "@example.com");

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        @Test
        void shouldReturn409WhenAddingDisabledUserToOrganization() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> target = registerAndLogin();
                String organizationId = createOrganization(owner);

                jdbcTemplate.update(
                                "UPDATE users SET status = 'DISABLED' WHERE id = ?",
                                UUID.fromString(target.get("userId")));

                ResponseEntity<Map> response = addOrganizationMember(
                                organizationId,
                                owner.get("accessToken"),
                                getUserEmail(target.get("userId")));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        @Test
        void shouldReturn400WhenAddingOrganizationMemberWithInvalidEmail() {
                Map<String, String> owner = registerAndLogin();
                String organizationId = createOrganization(owner);

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(owner.get("accessToken"));
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, String>> request = new HttpEntity<>(
                                Map.of("email", "not-an-email"),
                                headers);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/members",
                                HttpMethod.POST,
                                request,
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }

        @Test
        void shouldReturn401WhenAddingOrganizationMemberWithoutAuthentication() {
                Map<String, String> owner = registerAndLogin();
                String organizationId = createOrganization(owner);

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<Map<String, String>> request = new HttpEntity<>(
                                Map.of("email", "target@example.com"),
                                headers);

                ResponseEntity<Map> response = restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/members",
                                HttpMethod.POST,
                                request,
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        void shouldAllowOrganizationMemberToListOrganizationMembers() throws Exception {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> member = registerAndLogin();

                String organizationId = createOrganization(owner);
                addOrganizationMembership(organizationId, member, "ORG_MEMBER");

                ResponseEntity<String> response = getOrganizationMembers(
                                organizationId,
                                member.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();

                List<Map<String, Object>> members = objectMapper.readValue(
                                response.getBody(),
                                new com.fasterxml.jackson.core.type.TypeReference<>() {
                                });

                assertThat(members).hasSize(2);
                assertThat(members)
                                .extracting(memberResponse -> memberResponse.get("userId"))
                                .containsExactlyInAnyOrder(owner.get("userId"), member.get("userId"));

                assertThat(members)
                                .extracting(memberResponse -> memberResponse.get("organizationId"))
                                .containsOnly(organizationId);

                assertThat(members)
                                .extracting(memberResponse -> memberResponse.get("createdAt"))
                                .doesNotContainNull();
        }

        @Test
        void shouldReturn403WhenNonMemberListsOrganizationMembers() {
                Map<String, String> owner = registerAndLogin();
                Map<String, String> outsider = registerAndLogin();

                String organizationId = createOrganization(owner);

                ResponseEntity<String> response = getOrganizationMembers(
                                organizationId,
                                outsider.get("accessToken"));

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }
}
