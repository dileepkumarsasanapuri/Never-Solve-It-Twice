package com.neversolvetwice.knowledge.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;
import com.neversolvetwice.knowledge.model.EmbeddingResult;

/**
 * Deterministic retrieval quality evaluation harness for both hybrid and
 * lexical search modes. Establishes baseline correctness (decoy leakage == 0)
 * and ranking metrics (Recall@1/3/5, MRR, off-topic false positives) without
 * calling external AI/embedding providers or modifying production behavior.
 */
@SpringBootTest
@Testcontainers
class KnowledgeRetrievalEvaluationIntegrationTest {

    private static final String MODEL_ID = "eval:synthetic-8d-v1";
    private static final String WRONG_MODEL_ID = "other:legacy-model";
    private static final int DIMENSIONS = 8;
    private static final int TOP_K = 5;

    // Orthogonal topic axes for deterministic 8D unit-normalized embeddings:
    private static final int AXIS_AUTH = 0;
    private static final int AXIS_BILLING = 1;
    private static final int AXIS_DB = 2;
    private static final int AXIS_WORKER = 3;
    private static final int AXIS_FRONTEND = 4;
    private static final int AXIS_SEARCH = 5;
    private static final int AXIS_OFF_TOPIC_A = 6;
    private static final int AXIS_OFF_TOPIC_B = 7;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                    .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("never_solve_it_twice_retrieval_eval")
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
        registry.add("ai.worker.enabled", () -> "false");
        registry.add("knowledge.worker.enabled", () -> "false");
        registry.add("security.login.cleanup.enabled", () -> "false");
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private KnowledgeRetrievalRepository retrievalRepository;

    @Autowired
    private KnowledgeEmbeddingRepository embeddingRepository;

    private UUID orgId;
    private UUID projectId;
    private UUID otherProjectId;
    private UUID userId;
    private UUID reviewerId;

    private Map<String, UUID> idByName;
    private Map<UUID, String> nameById;
    private Set<UUID> eligibilityDecoyIds;
    private UUID wrongModelDecoyId;

    private record EvalDoc(
            String name,
            String component,
            String problem,
            String symptoms,
            String rootCause,
            String resolutionSteps,
            String verification,
            String[] tags,
            float[] embedding) {
    }

    private record GoldenQuery(
            String id,
            String description,
            String queryText,
            String preferredComponent,
            float[] queryEmbedding,
            String expectedDocName) {

        boolean isNegative() {
            return expectedDocName == null;
        }
    }

    private record ModeSummary(
            double recallAt1,
            double recallAt3,
            double recallAt5,
            double mrr,
            int offTopicFalsePositives,
            int eligibilityLeaks,
            int wrongModelHits) {
    }

    @BeforeEach
    void seedCorpus() {
        jdbcTemplate.execute(
                "TRUNCATE TABLE knowledge_embeddings, learning_reviews, outbox_events, "
                        + "learning_proposals, verification_records, resolutions, issues, "
                        + "project_memberships, organization_memberships, projects, organizations, users CASCADE");

        orgId = UUID.randomUUID();
        projectId = UUID.randomUUID();
        otherProjectId = UUID.randomUUID();
        userId = UUID.randomUUID();
        reviewerId = UUID.randomUUID();

        idByName = new LinkedHashMap<>();
        nameById = new LinkedHashMap<>();

        jdbcTemplate.update(
                """
                        INSERT INTO users (id, email, password_hash, display_name, status)
                        VALUES (?, ?, 'eval-hash', 'Eval User', 'ACTIVE')
                        """,
                userId,
                "eval-" + userId + "@example.com");

        jdbcTemplate.update(
                """
                        INSERT INTO users (id, email, password_hash, display_name, status)
                        VALUES (?, ?, 'eval-hash', 'Eval Reviewer', 'ACTIVE')
                        """,
                reviewerId,
                "reviewer-" + reviewerId + "@example.com");

        jdbcTemplate.update(
                """
                        INSERT INTO organizations (id, name, slug, created_by)
                        VALUES (?, 'Eval Org', ?, ?)
                        """,
                orgId,
                "eval-org-" + orgId.toString().substring(0, 8),
                userId);

        jdbcTemplate.update(
                """
                        INSERT INTO projects (id, organization_id, name, slug, created_by, status)
                        VALUES (?, ?, 'Eval Project', 'eval-project', ?, 'ACTIVE')
                        """,
                projectId, orgId, userId);

        jdbcTemplate.update(
                """
                        INSERT INTO projects (id, organization_id, name, slug, created_by, status)
                        VALUES (?, ?, 'Other Project', 'other-project', ?, 'ACTIVE')
                        """,
                otherProjectId, orgId, userId);

        List<EvalDoc> eligibleDocs = List.of(
                new EvalDoc(
                        "AUTH_JWT_REFRESH_RACE",
                        "auth",
                        "Concurrent refresh token rotation logs users out with REFRESH_TOKEN_REUSE_DETECTED",
                        "Simultaneous API requests fail with 401 token reuse error in production",
                        "Two browser tabs refreshed the same single-use refresh token concurrently",
                        "Serialize refresh calls through an in-flight promise guard in the BFF client",
                        "Verified with concurrent refresh unit and integration tests",
                        new String[] { "auth", "jwt", "refresh" },
                        unitVector(AXIS_AUTH, 0.94f, AXIS_FRONTEND, 0.34f)),
                new EvalDoc(
                        "AUTH_CLOCK_SKEW",
                        "auth",
                        "Valid JWT access tokens fail verification with JWT_EXPIRED_SKEW across replicas",
                        "Newly issued bearer tokens are intermittently rejected by one production node",
                        "Host clock drifted ahead by 90 seconds causing premature expiry checks",
                        "Enable NTP sync and configure 30 seconds JWT clock skew tolerance",
                        "Confirmed across two nodes with simulated clock offset",
                        new String[] { "auth", "jwt", "clock" },
                        unitVector(AXIS_AUTH, 0.97f, AXIS_WORKER, 0.24f)),
                new EvalDoc(
                        "AUTH_COOKIE_SAMESITE",
                        "auth",
                        "Session cookie dropped after OAuth redirect with SAMESITE_LAX_CALLBACK",
                        "Users return unauthenticated after SSO provider callback in production",
                        "POST callback dropped SameSite=Lax cookie on cross-site redirect",
                        "Switch OAuth callback to authorization code GET flow keeping SameSite=Lax",
                        "End-to-end SSO login test passed in Chrome and Safari",
                        new String[] { "auth", "cookie", "sso" },
                        unitVector(AXIS_AUTH, 0.90f, AXIS_FRONTEND, 0.43f)),
                new EvalDoc(
                        "BILLING_RENEWAL_RATE",
                        "billing",
                        "Renewal invoice double-applies annual discount with PREMIUM_CALC_ERROR",
                        "Production renewal totals are lower than contracted price",
                        "Discount percentage applied to both base rate and promotional adjustment",
                        "Compute renewal adjustment once before rounding line totals",
                        "Regression suite covering annual and monthly renewals passed",
                        new String[] { "billing", "premium", "renewal" },
                        unitVector(AXIS_BILLING, 0.98f, AXIS_DB, 0.19f)),
                new EvalDoc(
                        "BILLING_VAT_ROUNDING",
                        "billing",
                        "Multi-line tax invoice off by one cent with VAT_ROUNDING_MISMATCH",
                        "Accounting reconciliation error in production billing exports",
                        "Per-line rounding diverged from invoice-level HALF_UP tax rounding",
                        "Round VAT once per tax bucket using BigDecimal HALF_UP",
                        "Reconciliation passed for 10,000 synthetic invoices",
                        new String[] { "billing", "tax", "rounding" },
                        unitVector(AXIS_BILLING, 0.96f, AXIS_SEARCH, 0.28f)),
                new EvalDoc(
                        "BILLING_CURRENCY_SCALE",
                        "billing",
                        "Zero-decimal currency charged 100x too much with CURRENCY_SCALE_ERROR",
                        "JPY customer orders rejected by payment gateway in production",
                        "Assumed all ISO currencies use two decimal minor units",
                        "Lookup minor-unit exponent from Currency.getDefaultFractionDigits()",
                        "Verified USD, EUR, JPY, and KWD checkout calculations",
                        new String[] { "billing", "currency", "payments" },
                        unitVector(AXIS_BILLING, 0.95f, AXIS_FRONTEND, 0.31f)),
                new EvalDoc(
                        "DB_HIKARI_EXHAUSTION",
                        "database",
                        "HikariPool connection starvation with HIKARI_TIMEOUT_EXHAUSTED",
                        "API requests hang for 30s then fail with SQLTransientConnectionException",
                        "Streaming JDBC ResultSet left connection unclosed on early return",
                        "Wrap JdbcTemplate stream inside try-with-resources and add leak detection",
                        "Load test sustained 200 RPS with stable pool active count",
                        new String[] { "database", "hikari", "timeout" },
                        unitVector(AXIS_DB, 0.98f, AXIS_WORKER, 0.20f)),
                new EvalDoc(
                        "DB_DEADLOCK_LOCK_ORDER",
                        "database",
                        "PostgreSQL deadlock detected with PG_DEADLOCK_40P01 during batch update",
                        "Concurrent transactions aborted with SQLSTATE 40P01 error",
                        "Workers locked parent rows in arbitrary request order causing AB/BA cycle",
                        "Sort entity UUIDs deterministically before acquiring FOR UPDATE locks",
                        "Concurrent supersede and batch tests passed without deadlocks",
                        new String[] { "database", "postgres", "deadlock" },
                        unitVector(AXIS_DB, 0.96f, AXIS_WORKER, 0.28f)),
                new EvalDoc(
                        "OUTBOX_LEASE_RECOVERY",
                        "worker",
                        "Stuck PROCESSING outbox rows never reclaimed with OUTBOX_LEASE_STUCK",
                        "Approved learnings stay unindexed after worker crash in production",
                        "Claim query excluded expired lease_expires_at timestamps",
                        "Reclaim rows where lease_expires_at <= now using SKIP LOCKED",
                        "Testcontainers lease-expiry reclaim test passed",
                        new String[] { "worker", "outbox", "lease" },
                        unitVector(AXIS_WORKER, 0.97f, AXIS_DB, 0.24f)),
                new EvalDoc(
                        "OUTBOX_POISON_DEADLETTER",
                        "worker",
                        "Poison outbox message loops indefinitely with OUTBOX_RETRY_LOOP",
                        "Worker error logs repeat failed retry attempts forever in production",
                        "No max attempt limit transitioned event to dead-letter state",
                        "Dead-letter outbox event and mark proposal FAILED after 5 attempts",
                        "Verified fifth failure sets dead_lettered_at and stops retries",
                        new String[] { "worker", "outbox", "retry" },
                        unitVector(AXIS_WORKER, 0.96f, AXIS_SEARCH, 0.28f)),
                new EvalDoc(
                        "FRONTEND_CSRF_ORIGIN",
                        "frontend",
                        "Reverse proxy requests rejected 403 with CSRF_INVALID_ORIGIN",
                        "Authenticated POST actions fail with 403 origin error in production",
                        "Forwarded host header did not match raw request.url origin behind proxy",
                        "Configure explicit ALLOWED_ORIGINS allowlist for reverse proxy deployments",
                        "Unit tests cover proxy origin allowlist and rejection paths",
                        new String[] { "frontend", "csrf", "proxy" },
                        unitVector(AXIS_FRONTEND, 0.95f, AXIS_AUTH, 0.31f)),
                new EvalDoc(
                        "FRONTEND_HYDRATION_MISMATCH",
                        "frontend",
                        "Locale date string triggers React error with REACT_HYDRATION_418",
                        "Production browser console reports hydration text mismatch on dates",
                        "Server timezone formatted timestamp differently than client browser locale",
                        "Format timestamps deterministically in UTC or render locale time client-side",
                        "Verified clean hydration across UTC and Asia/Kolkata browsers",
                        new String[] { "frontend", "react", "hydration" },
                        unitVector(AXIS_FRONTEND, 0.98f, AXIS_SEARCH, 0.20f)),
                new EvalDoc(
                        "SEARCH_VECTOR_DIM_MISMATCH",
                        "knowledge",
                        "Embedding query fails with EMBEDDING_DIM_MISMATCH after model upgrade",
                        "Hybrid search returns 503 error after changing embedding model dimensions",
                        "Stored vectors still had legacy dimensions from previous provider model",
                        "Explicitly re-index approved learnings under new provider:model and dimensions",
                        "Verified dimension check rejects mismatched vectors safely",
                        new String[] { "knowledge", "embedding", "pgvector" },
                        unitVector(AXIS_SEARCH, 0.97f, AXIS_WORKER, 0.24f)),
                new EvalDoc(
                        "AUTH_SSO_LOGOUT_V2",
                        "auth",
                        "Updated SSO logout redirect handling with SSO_LOGOUT_REDIRECT_V2",
                        "Users stay signed into identity provider after clicking logout",
                        "New IdP tenant requires id_token_hint and post_logout_redirect_uri params",
                        "Include id_token_hint and validated allowlisted redirect URI on logout",
                        "Verified full IdP and BFF session termination",
                        new String[] { "auth", "sso", "logout" },
                        unitVector(AXIS_AUTH, 0.92f, AXIS_OFF_TOPIC_A, 0.15f, AXIS_FRONTEND, 0.36f)));

        for (EvalDoc doc : eligibleDocs) {
            UUID id = insertLearningProposal(
                    projectId, doc, "APPROVED", "INDEXED", 1, 1, null, null, null);
            insertEmbedding(projectId, id, 1, MODEL_ID, doc.embedding());
            idByName.put(doc.name(), id);
            nameById.put(id, doc.name());
        }

        UUID replacementSsoId = idByName.get("AUTH_SSO_LOGOUT_V2");

        // Decoys that MUST NEVER be returned by either hybrid or lexical search:
        UUID supersededId = insertLearningProposal(
                projectId,
                new EvalDoc(
                        "DECOY_SUPERSEDED_SSO",
                        "auth",
                        "Legacy SSO logout redirect SSO_LOGOUT_REDIRECT SSO_LOGOUT_REDIRECT_V2",
                        "Users stay signed into identity provider after clicking logout",
                        "Old guidance superseded by AUTH_SSO_LOGOUT_V2",
                        "Redirect to deprecated /logout endpoint",
                        "Superseded legacy fix",
                        new String[] { "auth", "sso", "logout" },
                        unitVector(AXIS_AUTH, 0.99f, AXIS_FRONTEND, 0.14f)),
                "SUPERSEDED",
                "INDEXED",
                1,
                1,
                replacementSsoId,
                null,
                null);
        insertEmbedding(projectId, supersededId, 1, MODEL_ID,
                unitVector(AXIS_AUTH, 0.99f, AXIS_FRONTEND, 0.14f));

        UUID revokedId = insertLearningProposal(
                projectId,
                new EvalDoc(
                        "DECOY_REVOKED_BILLING",
                        "billing",
                        "Revoked guidance for PREMIUM_CALC_ERROR renewal invoice",
                        "Production renewal totals are lower than contracted price PREMIUM_CALC_ERROR",
                        "Incorrect revoked diagnosis",
                        "Do not apply this revoked billing patch",
                        "Revoked after regression",
                        new String[] { "billing", "premium" },
                        unitVector(AXIS_BILLING, 1.0f)),
                "REVOKED",
                "INDEXED",
                1,
                1,
                null,
                Instant.now(),
                "Incorrect guidance caused billing regression");
        insertEmbedding(projectId, revokedId, 1, MODEL_ID, unitVector(AXIS_BILLING, 1.0f));

        // Stale embedding revision: proposal at rev 2, embedding stuck at rev 1.
        UUID staleRevisionId = insertLearningProposal(
                projectId,
                new EvalDoc(
                        "DECOY_STALE_REVISION",
                        "database",
                        "Stale PG_DEADLOCK_40P01 and HIKARI_TIMEOUT_EXHAUSTED guide",
                        "Database connections run out and deadlock error 40P01",
                        "Stale revision pending re-indexing",
                        "Old resolution steps from revision 1",
                        "Outdated embedding revision",
                        new String[] { "database", "hikari", "deadlock" },
                        unitVector(AXIS_DB, 1.0f)),
                "APPROVED",
                "INDEXED",
                2,
                2,
                null,
                null,
                null);
        insertEmbedding(projectId, staleRevisionId, 1, MODEL_ID, unitVector(AXIS_DB, 1.0f));

        // Wrong embedding model: proposal indexed with legacy model ID.
        UUID wrongModelId = insertLearningProposal(
                projectId,
                new EvalDoc(
                        "DECOY_WRONG_MODEL",
                        "worker",
                        "Legacy model OUTBOX_RETRY_LOOP and OUTBOX_LEASE_STUCK",
                        "Worker outbox retry failed error in production",
                        "Indexed under deprecated embedding model",
                        "Use current model embedding instead",
                        "Wrong model projection",
                        new String[] { "worker", "outbox" },
                        unitVector(AXIS_WORKER, 1.0f)),
                "APPROVED",
                "INDEXED",
                1,
                1,
                null,
                null,
                null);
        insertEmbedding(projectId, wrongModelId, 1, WRONG_MODEL_ID, unitVector(AXIS_WORKER, 1.0f));

        // Cross-project decoy: exact match living in another project.
        UUID crossProjectId = insertLearningProposal(
                otherProjectId,
                new EvalDoc(
                        "DECOY_CROSS_PROJECT",
                        "auth",
                        "Cross-project JWT_EXPIRED_SKEW REFRESH_TOKEN_REUSE_DETECTED",
                        "Secret tenant learning must never leak across projects",
                        "Belongs to otherProjectId",
                        "Tenant-isolated fix",
                        "Isolated project verification",
                        new String[] { "auth", "jwt" },
                        unitVector(AXIS_AUTH, 1.0f)),
                "APPROVED",
                "INDEXED",
                1,
                1,
                null,
                null,
                null);
        insertEmbedding(otherProjectId, crossProjectId, 1, MODEL_ID, unitVector(AXIS_AUTH, 1.0f));

        eligibilityDecoyIds = Set.of(supersededId, revokedId, staleRevisionId, crossProjectId);
        wrongModelDecoyId = wrongModelId;
        nameById.put(supersededId, "DECOY_SUPERSEDED_SSO");
        nameById.put(revokedId, "DECOY_REVOKED_BILLING");
        nameById.put(staleRevisionId, "DECOY_STALE_REVISION");
        nameById.put(wrongModelId, "DECOY_WRONG_MODEL");
        nameById.put(crossProjectId, "DECOY_CROSS_PROJECT");
    }

    @Test
    void evaluateBaselineHybridAndLexicalRetrieval() {
        List<GoldenQuery> queries = List.of(
                new GoldenQuery(
                        "Q1_EXACT_SIGNATURE_AUTH",
                        "Exact auth error signature with matching component",
                        "Title: Token logout\nError signature: REFRESH_TOKEN_REUSE_DETECTED\nEnvironment: Production",
                        "auth",
                        unitVector(AXIS_AUTH, 0.94f, AXIS_FRONTEND, 0.34f),
                        "AUTH_JWT_REFRESH_RACE"),
                new GoldenQuery(
                        "Q2_EXACT_SIGNATURE_BILLING",
                        "Exact billing signature with revoked decoy present",
                        "Error signature: PREMIUM_CALC_ERROR\nDescription: Renewal total mismatch in production",
                        "billing",
                        unitVector(AXIS_BILLING, 0.98f, AXIS_DB, 0.19f),
                        "BILLING_RENEWAL_RATE"),
                new GoldenQuery(
                        "Q3_EXACT_SIGNATURE_DB",
                        "Exact PostgreSQL deadlock signature with matching component",
                        "Error signature: PG_DEADLOCK_40P01\nDescription: Concurrent update aborted",
                        "database",
                        unitVector(AXIS_DB, 0.96f, AXIS_WORKER, 0.28f),
                        "DB_DEADLOCK_LOCK_ORDER"),
                new GoldenQuery(
                        "Q4_PARAPHRASE_HIKARI",
                        "Semantic paraphrase without exact error code",
                        "Description: database connections run out and API calls hang waiting for a slot",
                        "database",
                        unitVector(AXIS_DB, 0.97f, AXIS_WORKER, 0.24f),
                        "DB_HIKARI_EXHAUSTION"),
                new GoldenQuery(
                        "Q5_PARAPHRASE_CLOCK_SKEW",
                        "Semantic paraphrase for clock skew JWT rejection",
                        "Description: valid bearer tokens intermittently fail expiration checks on one server",
                        "auth",
                        unitVector(AXIS_AUTH, 0.97f, AXIS_WORKER, 0.24f),
                        "AUTH_CLOCK_SKEW"),
                new GoldenQuery(
                        "Q6_WRONG_COMPONENT_DEADLOCK",
                        "Exact DB deadlock signature reported under wrong component (billing)",
                        "Error signature: PG_DEADLOCK_40P01\nDescription: production error during renewal update",
                        "billing",
                        unitVector(AXIS_DB, 0.96f, AXIS_WORKER, 0.28f),
                        "DB_DEADLOCK_LOCK_ORDER"),
                new GoldenQuery(
                        "Q7_WRONG_COMPONENT_CSRF",
                        "Exact CSRF signature reported under wrong component (auth)",
                        "Error signature: CSRF_INVALID_ORIGIN\nDescription: 403 token error behind proxy in production",
                        "auth",
                        unitVector(AXIS_FRONTEND, 0.95f, AXIS_AUTH, 0.31f),
                        "FRONTEND_CSRF_ORIGIN"),
                new GoldenQuery(
                        "Q8_LOW_VECTOR_EXACT_SIGNATURE",
                        "Exact embedding dimension signature with weak orthogonal query vector",
                        "Error signature: EMBEDDING_DIM_MISMATCH",
                        "knowledge",
                        unitVector(AXIS_OFF_TOPIC_A, 0.99f, AXIS_SEARCH, 0.10f),
                        "SEARCH_VECTOR_DIM_MISMATCH"),
                new GoldenQuery(
                        "Q9_GENERIC_TERMS_WORKER",
                        "Generic production failure/retry terms under worker component",
                        "Description: worker failed retry error looping in production",
                        "worker",
                        unitVector(AXIS_WORKER, 0.95f, AXIS_SEARCH, 0.31f),
                        "OUTBOX_POISON_DEADLETTER"),
                new GoldenQuery(
                        "Q10_SUPERSEDED_REPLACEMENT",
                        "SSO logout query must return replacement and exclude superseded decoy",
                        "Error signature: SSO_LOGOUT_REDIRECT\nDescription: Users stay signed into identity provider",
                        "auth",
                        unitVector(AXIS_AUTH, 0.92f, AXIS_FRONTEND, 0.36f, AXIS_OFF_TOPIC_A, 0.15f),
                        "AUTH_SSO_LOGOUT_V2"),
                new GoldenQuery(
                        "Q11_OFF_TOPIC_MOBILE_PUSH",
                        "Unrelated iOS APNs push notification issue (negative)",
                        "Description: iOS APNs silent push notification badge count stale on lock screen",
                        "mobile",
                        unitVector(AXIS_OFF_TOPIC_A, 1.0f),
                        null),
                new GoldenQuery(
                        "Q12_OFF_TOPIC_PDF_FONTS",
                        "Unrelated PDF font issue with generic 'production error' and billing component (negative)",
                        "Description: production error rendering CJK font glyphs in exported PDF brochure",
                        "billing",
                        unitVector(AXIS_OFF_TOPIC_B, 1.0f),
                        null));

        ModeSummary hybridSummary = evaluateMode("HYBRID", queries, true);
        ModeSummary lexicalSummary = evaluateMode("LEXICAL", queries, false);

        System.out.println("\n================ RETRIEVAL EVALUATION SUMMARY ================");
        System.out.printf("%-28s %-12s %-12s%n", "Metric", "Hybrid", "Lexical");
        System.out.printf("%-28s %-12.3f %-12.3f%n", "Recall@1", hybridSummary.recallAt1(), lexicalSummary.recallAt1());
        System.out.printf("%-28s %-12.3f %-12.3f%n", "Recall@3", hybridSummary.recallAt3(), lexicalSummary.recallAt3());
        System.out.printf("%-28s %-12.3f %-12.3f%n", "Recall@5", hybridSummary.recallAt5(), lexicalSummary.recallAt5());
        System.out.printf("%-28s %-12.3f %-12.3f%n", "MRR", hybridSummary.mrr(), lexicalSummary.mrr());
        System.out.printf("%-32s %-12d %-12d%n", "Off-topic false positives",
                hybridSummary.offTopicFalsePositives(), lexicalSummary.offTopicFalsePositives());
        System.out.printf("%-32s %-12d %-12d%n", "Eligibility leaks",
                hybridSummary.eligibilityLeaks(), lexicalSummary.eligibilityLeaks());
        System.out.printf("%-32s %-12d %-12d%n", "Wrong-model hits",
                hybridSummary.wrongModelHits(), lexicalSummary.wrongModelHits());
        System.out.println("==============================================================\n");

        // Correctness gate: unauthorized, stale, revoked, or superseded records
        // must NEVER leak into either retrieval mode.
        assertThat(hybridSummary.eligibilityLeaks())
                .as("Hybrid retrieval must never leak eligibility decoys")
                .isZero();
        assertThat(lexicalSummary.eligibilityLeaks())
                .as("Lexical retrieval must never leak eligibility decoys")
                .isZero();

        // Hybrid retrieval filters strictly by embedding_model_id; lexical
        // retrieval intentionally permits approved current-revision learnings
        // indexed under older embedding models (reported above, not asserted 0).
        assertThat(hybridSummary.wrongModelHits())
                .as("Hybrid retrieval must never return wrong-model embeddings")
                .isZero();

        // Hybrid baseline keeps off-topic negative queries empty.
        assertThat(hybridSummary.offTopicFalsePositives())
                .as("Hybrid retrieval must not return off-topic false positives")
                .isZero();
    }

    private ModeSummary evaluateMode(
            String modeName,
            List<GoldenQuery> queries,
            boolean hybrid) {

        System.out.println("\n--- " + modeName + " PER-QUERY RANKINGS ---");

        int positiveCount = 0;
        int hitAt1 = 0;
        int hitAt3 = 0;
        int hitAt5 = 0;
        double mrrSum = 0.0;
        int offTopicFalsePositives = 0;
        int eligibilityLeaks = 0;
        int wrongModelHits = 0;

        for (GoldenQuery query : queries) {
            List<KnowledgeSearchResult> results = (hybrid
                    ? retrievalRepository.searchWithComponentBoost(
                            orgId,
                            projectId,
                            null,
                            query.preferredComponent(),
                            null,
                            MODEL_ID,
                            DIMENSIONS,
                            query.queryText(),
                            query.queryEmbedding(),
                            PageRequest.of(0, TOP_K))
                    : retrievalRepository.lexicalSearchWithComponentBoost(
                            orgId,
                            projectId,
                            null,
                            query.preferredComponent(),
                            null,
                            query.queryText(),
                            PageRequest.of(0, TOP_K)))
                    .getContent();

            List<String> rankedDescriptions = new ArrayList<>();
            int expectedRank = -1;

            for (int i = 0; i < results.size(); i++) {
                KnowledgeSearchResult result = results.get(i);
                String name = nameById.getOrDefault(result.id(), result.id().toString());
                String marker = "";

                if (eligibilityDecoyIds.contains(result.id())) {
                    eligibilityLeaks++;
                    marker = " [ELIGIBILITY LEAK!]";
                } else if (wrongModelDecoyId.equals(result.id())) {
                    wrongModelHits++;
                    marker = hybrid ? " [WRONG-MODEL LEAK!]" : " [WRONG-MODEL]";
                } else if (name.equals(query.expectedDocName())) {
                    expectedRank = i + 1;
                    marker = " [EXPECTED]";
                }

                rankedDescriptions.add("#" + (i + 1) + " " + name + " (" + result.component() + ")" + marker);
            }

            if (query.isNegative()) {
                if (!results.isEmpty()) {
                    offTopicFalsePositives++;
                }
                System.out.printf("[%s] (NEGATIVE, pref=%s) -> %s%n",
                        query.id(),
                        query.preferredComponent(),
                        results.isEmpty() ? "<empty (PASS)>" : rankedDescriptions + " [FALSE POSITIVE]");
            } else {
                positiveCount++;
                if (expectedRank == 1) hitAt1++;
                if (expectedRank > 0 && expectedRank <= 3) hitAt3++;
                if (expectedRank > 0 && expectedRank <= 5) hitAt5++;
                if (expectedRank > 0) mrrSum += 1.0 / expectedRank;

                System.out.printf("[%s] (expected=%s, pref=%s, rank=%s) -> %s%n",
                        query.id(),
                        query.expectedDocName(),
                        query.preferredComponent(),
                        expectedRank > 0 ? String.valueOf(expectedRank) : "MISS",
                        results.isEmpty() ? "<empty>" : rankedDescriptions);
            }
        }

        return new ModeSummary(
                (double) hitAt1 / positiveCount,
                (double) hitAt3 / positiveCount,
                (double) hitAt5 / positiveCount,
                mrrSum / positiveCount,
                offTopicFalsePositives,
                eligibilityLeaks,
                wrongModelHits);
    }

    private UUID insertLearningProposal(
            UUID targetProjectId,
            EvalDoc doc,
            String lifecycleStatus,
            String indexingStatus,
            int revision,
            int approvedRevision,
            UUID supersededByLearningId,
            Instant revokedAt,
            String revocationReason) {

        UUID issueId = UUID.randomUUID();
        UUID resolutionId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();

        jdbcTemplate.update(
                """
                        INSERT INTO issues (
                            id, organization_id, project_id, created_by,
                            title, description, component, status
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, 'RESOLVED')
                        """,
                issueId, orgId, targetProjectId, userId,
                doc.name(), doc.problem(), doc.component());

        jdbcTemplate.update(
                """
                        INSERT INTO resolutions (
                            id, organization_id, project_id, issue_id, author_id,
                            change_summary, resolution_steps, status
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, 'VERIFIED')
                        """,
                resolutionId, orgId, targetProjectId, issueId, userId,
                "Resolved " + doc.name(), doc.resolutionSteps());

        jdbcTemplate.update(
                """
                        INSERT INTO learning_proposals (
                            id, organization_id, project_id, source_resolution_id, proposer_id,
                            problem, symptoms, component, root_cause, resolution_steps,
                            affected_versions, verification, tags,
                            lifecycle_status, indexing_status, revision, version,
                            superseded_by_learning_id,
                            approved_by, approved_revision, approved_at,
                            revoked_by, revoked_at, revocation_reason
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, CURRENT_TIMESTAMP, ?, ?, ?)
                        """,
                proposalId,
                orgId,
                targetProjectId,
                resolutionId,
                userId,
                doc.problem(),
                doc.symptoms(),
                doc.component(),
                doc.rootCause(),
                doc.resolutionSteps(),
                new String[] { "1.0" },
                doc.verification(),
                doc.tags(),
                lifecycleStatus,
                indexingStatus,
                revision,
                supersededByLearningId,
                reviewerId,
                approvedRevision,
                revokedAt != null ? reviewerId : null,
                revokedAt != null ? java.sql.Timestamp.from(revokedAt) : null,
                revocationReason);

        return proposalId;
    }

    private void insertEmbedding(
            UUID targetProjectId,
            UUID learningId,
            int revision,
            String modelId,
            float[] vector) {

        List<Double> values = new ArrayList<>(vector.length);
        for (float v : vector) {
            values.add((double) v);
        }

        String hash = String.format("%064x", Math.abs(learningId.hashCode()));
        int inserted = embeddingRepository.upsertIfNotOlder(
                learningId,
                orgId,
                targetProjectId,
                revision,
                modelId,
                vector.length,
                hash,
                new EmbeddingResult(values));

        assertThat(inserted).isEqualTo(1);
    }

    private static float[] unitVector(Object... axisValuePairs) {
        float[] vec = new float[DIMENSIONS];
        for (int i = 0; i < axisValuePairs.length; i += 2) {
            int axis = (Integer) axisValuePairs[i];
            float val = (Float) axisValuePairs[i + 1];
            vec[axis] = val;
        }
        double normSq = 0.0;
        for (float v : vec) {
            normSq += v * v;
        }
        double norm = Math.sqrt(normSq);
        if (norm > 0.0) {
            for (int i = 0; i < vec.length; i++) {
                vec[i] = (float) (vec[i] / norm);
            }
        }
        return vec;
    }
}
