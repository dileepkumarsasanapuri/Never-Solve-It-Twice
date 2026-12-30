package com.neversolvetwice.issue.service;

import org.junit.jupiter.api.BeforeEach;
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
import com.neversolvetwice.issue.ai.model.IssueAnalysisResult;
import com.neversolvetwice.issue.ai.port.ChatModelPort;

import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
                "ai.chat.enabled=true",
                "ai.chat.api-key=test-api-key"
})
@Testcontainers
class IssueAnalysisLifecycleServiceIntegrationTest {

        @Container
        static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
                        DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                                        .asCompatibleSubstituteFor("postgres"))
                        .withDatabaseName("never_solve_it_twice_lifecycle_test")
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

        @Autowired
        private IssueAnalysisLifecycleService lifecycleService;
        @Autowired
        private IssueAnalysisExecutionService executionService;

        @MockitoBean
        private ChatModelPort chatModelPort;

        private Map<String, String> registerAndLogin() {

                String email = "lifecycle-" + UUID.randomUUID() + "@example.com";
                String password = "StrongPassword123!";

                ResponseEntity<Map> registration = restTemplate.postForEntity(
                                "/api/v1/auth/register",
                                Map.of(
                                                "email", email,
                                                "password", password,
                                                "displayName", "Lifecycle Integration User"),
                                Map.class);

                assertThat(registration.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);

                assertThat(registration.getBody()).isNotNull();

                ResponseEntity<Map> login = restTemplate.postForEntity(
                                "/api/v1/auth/login",
                                Map.of(
                                                "email", email,
                                                "password", password),
                                Map.class);

                assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(login.getBody()).isNotNull();

                return Map.of(
                                "userId", registration.getBody().get("id").toString(),
                                "accessToken",
                                login.getBody().get("accessToken").toString());
        }

        private HttpHeaders createAuthHeaders(String accessToken) {

                HttpHeaders headers = new HttpHeaders();
                headers.setBearerAuth(accessToken);
                headers.setContentType(MediaType.APPLICATION_JSON);

                return headers;
        }

        private String createProject(Map<String, String> user) {

                ResponseEntity<Map> organizationResponse = restTemplate.exchange(
                                "/api/v1/organizations",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "name", "Lifecycle Test Organization",
                                                                "slug", "lifecycle-org-" + UUID.randomUUID()),
                                                createAuthHeaders(user.get("accessToken"))),
                                Map.class);

                assertThat(organizationResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);

                assertThat(organizationResponse.getBody()).isNotNull();

                String organizationId = organizationResponse.getBody().get("id").toString();

                ResponseEntity<Map> projectResponse = restTemplate.exchange(
                                "/api/v1/organizations/" + organizationId + "/projects",
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "name", "Lifecycle Test Project",
                                                                "slug", "lifecycle-project-" + UUID.randomUUID(),
                                                                "description", "Project for lifecycle tests"),
                                                createAuthHeaders(user.get("accessToken"))),
                                Map.class);

                assertThat(projectResponse.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);

                assertThat(projectResponse.getBody()).isNotNull();

                String projectId = projectResponse.getBody().get("id").toString();

                return organizationId + ":" + projectId;
        }

        private String createIssue(
                        String organizationId,
                        String projectId,
                        String accessToken) {

                String issueUrl = "/api/v1/organizations/" + organizationId
                                + "/projects/" + projectId + "/issues";

                ResponseEntity<Map> response = restTemplate.exchange(
                                issueUrl,
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                Map.of(
                                                                "title", "Incorrect premium calculation",
                                                                "description",
                                                                "Premium is calculated incorrectly during renewal.",
                                                                "component", "premium",
                                                                "errorSignature", "PREMIUM_CALCULATION_ERROR",
                                                                "environment", "Production",
                                                                "affectedVersion", "1.0.0"),
                                                createAuthHeaders(accessToken)),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                return response.getBody().get("id").toString();
        }

        private UUID createQueuedAnalysis(Map<String, String> user) {

                String[] identifiers = createProject(user).split(":");

                String organizationId = identifiers[0];
                String projectId = identifiers[1];

                String issueId = createIssue(
                                organizationId,
                                projectId,
                                user.get("accessToken"));

                String analysisUrl = "/api/v1/organizations/" + organizationId
                                + "/projects/" + projectId
                                + "/issues/" + issueId + "/analyses";

                ResponseEntity<Map> response = restTemplate.exchange(
                                analysisUrl,
                                HttpMethod.POST,
                                new HttpEntity<>(
                                                createAuthHeaders(user.get("accessToken"))),
                                Map.class);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(response.getBody()).isNotNull();

                return UUID.fromString(response.getBody().get("id").toString());
        }

        private void assertClaimedContext(
                        ClaimedIssueAnalysis claimed,
                        UUID analysisId,
                        String requesterId) {

                Map<String, Object> row = jdbcTemplate.queryForMap(
                                """
                                SELECT organization_id, project_id, issue_id, requested_by
                                FROM issue_analyses
                                WHERE id = ?
                                """,
                                analysisId);

                assertThat(claimed.organizationId())
                                .isEqualTo(UUID.fromString(row.get("organization_id").toString()));

                assertThat(claimed.projectId())
                                .isEqualTo(UUID.fromString(row.get("project_id").toString()));

                assertThat(claimed.issueId())
                                .isEqualTo(UUID.fromString(row.get("issue_id").toString()));

                assertThat(claimed.requestedBy())
                                .isEqualTo(UUID.fromString(row.get("requested_by").toString()));

                assertThat(claimed.requestedBy())
                                .isEqualTo(UUID.fromString(requesterId));
        }

        @Test
        void shouldStartAndCompleteAnalysisSuccessfully() {

                Map<String, String> user = registerAndLogin();

                UUID analysisId = createQueuedAnalysis(user);

                ClaimedIssueAnalysis claimed = lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                var input = claimed.input();

                assertThat(input.title())
                                .isEqualTo("Incorrect premium calculation");

                assertThat(input.description())
                                .isEqualTo("Premium is calculated incorrectly during renewal.");

                assertThat(input.component()).isEqualTo("premium");

                assertThat(input.errorSignature())
                                .isEqualTo("PREMIUM_CALCULATION_ERROR");

                assertThat(input.environment()).isEqualTo("Production");

                assertThat(input.affectedVersion()).isEqualTo("1.0.0");

                Map<String, Object> processingRow = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, provider, model, started_at
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(processingRow.get("status")).isEqualTo("PROCESSING");
                assertThat(processingRow.get("provider")).isEqualTo("test-provider");
                assertThat(processingRow.get("model")).isEqualTo("test-model");
                assertThat(processingRow.get("started_at")).isNotNull();

                String result = """
                                {
                                    "summary": "Incorrect premium calculation",
                                    "probableRootCause": "Incorrect renewal logic",
                                    "confidence": 0.92
                                }
                                """;

                lifecycleService.complete(
                                analysisId,
                                claimed.claimToken(),
                                result);

                Map<String, Object> completedRow = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, result, error_code, error_message,
                                                       completed_at
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(completedRow.get("status")).isEqualTo("COMPLETED");
                assertThat(completedRow.get("result").toString())
                                .contains("Incorrect premium calculation");
                assertThat(completedRow.get("error_code")).isNull();
                assertThat(completedRow.get("error_message")).isNull();
                assertThat(completedRow.get("completed_at")).isNotNull();
        }

        @Test
        void shouldPersistFailedAnalysis() {

                Map<String, String> user = registerAndLogin();

                UUID analysisId = createQueuedAnalysis(user);

                ClaimedIssueAnalysis claimed = lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                lifecycleService.fail(
                                analysisId,
                                claimed.claimToken(),
                                "AI_ANALYSIS_FAILED",
                                "AI analysis could not be completed. Please try again.");

                Map<String, Object> failedRow = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, result, error_code, error_message,
                                                       completed_at
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(failedRow.get("status")).isEqualTo("FAILED");
                assertThat(failedRow.get("result")).isNull();

                assertThat(failedRow.get("error_code"))
                                .isEqualTo("AI_ANALYSIS_FAILED");

                assertThat(failedRow.get("error_message"))
                                .isEqualTo(
                                                "AI analysis could not be completed. Please try again.");

                assertThat(failedRow.get("completed_at")).isNotNull();
        }

        @Test
        void shouldRejectCompletingQueuedAnalysis() {

                Map<String, String> user = registerAndLogin();

                UUID analysisId = createQueuedAnalysis(user);

                assertThrows(
                                IllegalStateException.class,
                                () -> lifecycleService.complete(
                                                analysisId,
                                                UUID.randomUUID(),
                                                "{\"summary\":\"Test result\"}"));

                String status = jdbcTemplate.queryForObject(
                                "SELECT status FROM issue_analyses WHERE id = ?",
                                String.class,
                                analysisId);

                assertThat(status).isEqualTo("QUEUED");
        }

        @Test
        void shouldExecuteAnalysisAndPersistCompletedResult() {

                Map<String, String> user = registerAndLogin();

                UUID analysisId = createQueuedAnalysis(user);

                IssueAnalysisResult aiResult = new IssueAnalysisResult(
                                "Incorrect premium calculation",
                                "Incorrect renewal calculation logic",
                                List.of("Incorrect calculation path"),
                                List.of("Inspect renewal calculation"),
                                List.of("Correct the calculation logic"),
                                0.92);

                when(chatModelPort.providerName()).thenReturn("groq");
                when(chatModelPort.modelName()).thenReturn("test-model");
                when(chatModelPort.analyze(
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.anyList()))
                                .thenReturn(aiResult);

                executionService.execute(analysisId);

                Map<String, Object> completedRow = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, provider, model, result,
                                                       error_code, error_message,
                                                       started_at, completed_at
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(completedRow.get("status")).isEqualTo("COMPLETED");
                assertThat(completedRow.get("provider")).isEqualTo("groq");
                assertThat(completedRow.get("model")).isEqualTo("test-model");

                assertThat(completedRow.get("result").toString())
                                .contains("Incorrect premium calculation")
                                .contains("Incorrect renewal calculation logic");

                assertThat(completedRow.get("error_code")).isNull();
                assertThat(completedRow.get("error_message")).isNull();
                assertThat(completedRow.get("started_at")).isNotNull();
                assertThat(completedRow.get("completed_at")).isNotNull();

                org.mockito.Mockito.verify(chatModelPort)
                                .analyze(
                                                org.mockito.ArgumentMatchers.any(),
                                                org.mockito.ArgumentMatchers.anyList());
        }

        @Test
        void shouldPersistFailedStatusWhenAiProviderFails() {

                Map<String, String> user = registerAndLogin();

                UUID analysisId = createQueuedAnalysis(user);

                when(chatModelPort.providerName()).thenReturn("groq");
                when(chatModelPort.modelName()).thenReturn("test-model");

                when(chatModelPort.analyze(
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.anyList()))
                                .thenThrow(new RuntimeException("Simulated provider failure"));

                assertDoesNotThrow(() -> executionService.execute(analysisId));

                Map<String, Object> failedRow = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, result, error_code,
                                                       error_message, started_at, completed_at
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(failedRow.get("status")).isEqualTo("FAILED");
                assertThat(failedRow.get("result")).isNull();

                assertThat(failedRow.get("error_code"))
                                .isEqualTo("AI_ANALYSIS_FAILED");

                assertThat(failedRow.get("error_message"))
                                .isEqualTo(
                                                "AI analysis could not be completed. Please try again.");

                assertThat(failedRow.get("started_at")).isNotNull();
                assertThat(failedRow.get("completed_at")).isNotNull();

                org.mockito.Mockito.verify(chatModelPort)
                                .analyze(
                                                org.mockito.ArgumentMatchers.any(),
                                                org.mockito.ArgumentMatchers.anyList());
        }

        @Test
        void shouldClaimNextQueuedAnalysisAndMarkItProcessing() {

                Map<String, String> user = registerAndLogin();

                UUID analysisId = createQueuedAnalysis(user);

                Optional<ClaimedIssueAnalysis> claimed = lifecycleService.claimNext(
                                "test-provider",
                                "test-model");

                assertThat(claimed).isPresent();

                assertClaimedContext(claimed.get(), analysisId, user.get("userId"));

                assertThat(claimed.get().analysisId())
                                .isEqualTo(analysisId);

                assertThat(claimed.get().claimToken()).isNotNull();

                assertThat(claimed.get().input().title())
                                .isEqualTo("Incorrect premium calculation");

                assertThat(claimed.get().input().description())
                                .isEqualTo(
                                                "Premium is calculated incorrectly during renewal.");

                Map<String, Object> row = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, provider, model,
                                                       started_at, completed_at,
                                                       claim_token, lease_expires_at
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(row.get("status")).isEqualTo("PROCESSING");
                assertThat(row.get("provider")).isEqualTo("test-provider");
                assertThat(row.get("model")).isEqualTo("test-model");
                assertThat(row.get("started_at")).isNotNull();
                assertThat(row.get("completed_at")).isNull();
                assertThat(row.get("claim_token"))
                                .isEqualTo(claimed.get().claimToken());
                assertThat(row.get("lease_expires_at")).isNotNull();
                assertThat(((Timestamp) row.get("lease_expires_at")).toInstant())
                                .isAfter(Instant.now());
        }

        @Test
        void shouldRecoverAndReclaimExpiredAnalysis() {

                Map<String, String> user = registerAndLogin();
                UUID analysisId = createQueuedAnalysis(user);

                ClaimedIssueAnalysis originalClaim = lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                jdbcTemplate.update(
                                """
                                                UPDATE issue_analyses
                                                SET lease_expires_at = ?
                                                WHERE id = ?
                                                """,
                                Timestamp.from(Instant.now().minusSeconds(10)),
                                analysisId);

                Optional<ClaimedIssueAnalysis> recoveredClaim = lifecycleService.claimNext(
                                "test-provider",
                                "test-model");

                assertThat(recoveredClaim).isPresent();
                assertThat(recoveredClaim.get().analysisId()).isEqualTo(analysisId);

                assertThat(recoveredClaim.get().claimToken())
                                .isNotEqualTo(originalClaim.claimToken());

                Map<String, Object> row = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, claim_token, lease_expires_at, version
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(row.get("status")).isEqualTo("PROCESSING");
                assertThat(row.get("claim_token"))
                                .isEqualTo(recoveredClaim.get().claimToken());

                assertThat(((Timestamp) row.get("lease_expires_at"))
                                .toInstant()).isAfter(Instant.now());

                assertThrows(
                                IllegalStateException.class,
                                () -> lifecycleService.complete(
                                                analysisId,
                                                originalClaim.claimToken(),
                                                "{\"summary\":\"Stale result\"}"));
        }

        @Test
        void shouldNotRecoverAnalysisWithActiveLease() {

                Map<String, String> user = registerAndLogin();
                UUID analysisId = createQueuedAnalysis(user);

                ClaimedIssueAnalysis originalClaim = lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                Optional<ClaimedIssueAnalysis> nextClaim = lifecycleService.claimNext(
                                "test-provider",
                                "test-model");

                assertThat(nextClaim).isEmpty();

                Map<String, Object> row = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, claim_token
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(row.get("status")).isEqualTo("PROCESSING");
                assertThat(row.get("claim_token"))
                                .isEqualTo(originalClaim.claimToken());
        }

        @Test
        void shouldNeverRecoverCompletedAnalysis() {

                Map<String, String> user = registerAndLogin();
                UUID analysisId = createQueuedAnalysis(user);

                ClaimedIssueAnalysis claimed = lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                lifecycleService.complete(
                                analysisId,
                                claimed.claimToken(),
                                "{\"summary\":\"Completed successfully\"}");

                Optional<ClaimedIssueAnalysis> nextClaim = lifecycleService.claimNext(
                                "test-provider",
                                "test-model");

                assertThat(nextClaim).isEmpty();

                String status = jdbcTemplate.queryForObject(
                                "SELECT status FROM issue_analyses WHERE id = ?",
                                String.class,
                                analysisId);

                assertThat(status).isEqualTo("COMPLETED");
        }

        @BeforeEach
        void cleanUpAnalyses() {
                jdbcTemplate.update("DELETE FROM issue_analyses");
        }

        @Test
        void shouldReturnEmptyWhenNoQueuedAnalysisExists() {

                Optional<ClaimedIssueAnalysis> claimed = lifecycleService.claimNext(
                                "test-provider",
                                "test-model");

                assertThat(claimed).isEmpty();
        }

        @Test
        void shouldClaimSpecificQueuedAnalysisById() {

                Map<String, String> user = registerAndLogin();

                UUID analysisId = createQueuedAnalysis(user);

                ClaimedIssueAnalysis claimed = lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                assertThat(claimed.analysisId()).isEqualTo(analysisId);
                assertClaimedContext(claimed, analysisId, user.get("userId"));
                assertThat(claimed.claimToken()).isNotNull();
                assertThat(claimed.input().title())
                                .isEqualTo("Incorrect premium calculation");

                Map<String, Object> row = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, claim_token, lease_expires_at
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(row.get("status")).isEqualTo("PROCESSING");

                assertThat(row.get("claim_token"))
                                .isEqualTo(claimed.claimToken());

                assertThat(((Timestamp) row.get("lease_expires_at"))
                                .toInstant())
                                .isAfter(Instant.now());
        }

        @Test
        void shouldRenewLeaseAndPersistNewExpiry() {

                Map<String, String> user = registerAndLogin();
                UUID analysisId = createQueuedAnalysis(user);

                ClaimedIssueAnalysis claimed = lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                Timestamp previousExpiry = jdbcTemplate.queryForObject(
                                "SELECT lease_expires_at FROM issue_analyses WHERE id = ?",
                                Timestamp.class,
                                analysisId);

                assertThat(previousExpiry).isNotNull();

                lifecycleService.renewLease(
                                analysisId,
                                claimed.claimToken());

                Map<String, Object> renewedRow = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, claim_token, lease_expires_at
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                Timestamp renewedExpiry = (Timestamp) renewedRow.get("lease_expires_at");

                assertThat(renewedRow.get("status")).isEqualTo("PROCESSING");
                assertThat(renewedRow.get("claim_token"))
                                .isEqualTo(claimed.claimToken());

                assertThat(renewedExpiry.toInstant())
                                .isAfter(previousExpiry.toInstant());

                assertThat(renewedExpiry.toInstant())
                                .isAfter(Instant.now());
        }

        @Test
        void shouldRejectLeaseRenewalWithIncorrectClaimToken() {

                Map<String, String> user = registerAndLogin();
                UUID analysisId = createQueuedAnalysis(user);

                ClaimedIssueAnalysis claimed = lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                Timestamp previousExpiry = jdbcTemplate.queryForObject(
                                "SELECT lease_expires_at FROM issue_analyses WHERE id = ?",
                                Timestamp.class,
                                analysisId);

                assertThrows(
                                IllegalStateException.class,
                                () -> lifecycleService.renewLease(
                                                analysisId,
                                                UUID.randomUUID()));

                Timestamp currentExpiry = jdbcTemplate.queryForObject(
                                "SELECT lease_expires_at FROM issue_analyses WHERE id = ?",
                                Timestamp.class,
                                analysisId);

                assertThat(currentExpiry).isEqualTo(previousExpiry);

                assertThat(claimed.claimToken()).isNotNull();
        }

        @Test
        void shouldFailExpiredLeaseAfterMaxRecoveriesAndStopRequeuing() {

                Map<String, String> user = registerAndLogin();
                UUID analysisId = createQueuedAnalysis(user);

                // Initial claim (lease_recovery_count = 0).
                Optional<ClaimedIssueAnalysis> initial = lifecycleService.claimNext(
                                "test-provider",
                                "test-model");

                assertThat(initial).isPresent();
                assertThat(initial.get().analysisId()).isEqualTo(analysisId);

                // Allow exactly MAX_LEASE_RECOVERIES automatic recoveries.
                for (int recovery = 1; recovery <= IssueAnalysisLifecycleService.MAX_LEASE_RECOVERIES; recovery++) {
                        jdbcTemplate.update(
                                        """
                                                        UPDATE issue_analyses
                                                        SET lease_expires_at = ?
                                                        WHERE id = ?
                                                        """,
                                        Timestamp.from(Instant.now().minusSeconds(1)),
                                        analysisId);

                        Optional<ClaimedIssueAnalysis> recovered = lifecycleService.claimNext(
                                        "test-provider",
                                        "test-model");

                        assertThat(recovered).isPresent();
                        assertThat(recovered.get().analysisId()).isEqualTo(analysisId);

                        Integer recoveryCount = jdbcTemplate.queryForObject(
                                        "SELECT lease_recovery_count FROM issue_analyses WHERE id = ?",
                                        Integer.class,
                                        analysisId);

                        assertThat(recoveryCount).isEqualTo(recovery);
                }

                // Final expiry after exhausting recoveries must transition to FAILED.
                jdbcTemplate.update(
                                """
                                                UPDATE issue_analyses
                                                SET lease_expires_at = ?
                                                WHERE id = ?
                                                """,
                                Timestamp.from(Instant.now().minusSeconds(1)),
                                analysisId);

                Optional<ClaimedIssueAnalysis> afterExhaustion = lifecycleService.claimNext(
                                "test-provider",
                                "test-model");

                assertThat(afterExhaustion).isEmpty();

                Map<String, Object> failedRow = jdbcTemplate.queryForMap(
                                """
                                                SELECT status, error_code, error_message,
                                                       claim_token, lease_expires_at,
                                                       lease_recovery_count, completed_at, started_at
                                                FROM issue_analyses
                                                WHERE id = ?
                                                """,
                                analysisId);

                assertThat(failedRow.get("status")).isEqualTo("FAILED");
                assertThat(failedRow.get("error_code")).isEqualTo("LEASE_EXPIRED_MAX_RETRIES");
                assertThat(failedRow.get("error_message")).isNotNull();
                assertThat(failedRow.get("claim_token")).isNull();
                assertThat(failedRow.get("lease_expires_at")).isNull();
                assertThat(failedRow.get("lease_recovery_count"))
                                .isEqualTo(IssueAnalysisLifecycleService.MAX_LEASE_RECOVERIES);
                assertThat(((Timestamp) failedRow.get("completed_at")).toInstant())
                                .isAfterOrEqualTo(((Timestamp) failedRow.get("started_at")).toInstant());
        }

        @Test
        void shouldRejectLeaseRenewalAfterLeaseExpires() {

                Map<String, String> user = registerAndLogin();
                UUID analysisId = createQueuedAnalysis(user);

                ClaimedIssueAnalysis claimed = lifecycleService.claimById(
                                analysisId,
                                "test-provider",
                                "test-model");

                jdbcTemplate.update(
                                """
                                                UPDATE issue_analyses
                                                SET lease_expires_at = ?
                                                WHERE id = ?
                                                """,
                                Timestamp.from(Instant.now().minusSeconds(1)),
                                analysisId);

                assertThrows(
                                IllegalStateException.class,
                                () -> lifecycleService.renewLease(
                                                analysisId,
                                                claimed.claimToken()));

                Timestamp currentExpiry = jdbcTemplate.queryForObject(
                                "SELECT lease_expires_at FROM issue_analyses WHERE id = ?",
                                Timestamp.class,
                                analysisId);

                assertThat(currentExpiry.toInstant())
                                .isBefore(Instant.now());
        }
}