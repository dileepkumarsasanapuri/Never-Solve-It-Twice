package com.neversolvetwice.repository.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@Testcontainers
class V15RepositoryIntegrationMigrationTest {

    private static final String SHA_A = "a".repeat(40);
    private static final String SHA_B = "b".repeat(40);
    private static final String HASH_A = "0".repeat(64);
    private static final String HASH_B = "1".repeat(64);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                    .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("never_solve_it_twice_v15_test")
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
    private JdbcTemplate jdbcTemplate;

    private UUID userId;
    private UUID orgId;
    private UUID projectId;
    private UUID repoId;
    private UUID syncId;
    private UUID revisionId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE
                    github_webhook_deliveries,
                    repository_code_chunks,
                    repository_files,
                    repository_revisions,
                    repository_syncs,
                    project_repositories,
                    project_memberships,
                    projects,
                    organization_memberships,
                    organizations,
                    users
                CASCADE
                """);

        userId = UUID.randomUUID();
        orgId = UUID.randomUUID();
        projectId = UUID.randomUUID();
        repoId = UUID.randomUUID();
        syncId = UUID.randomUUID();
        revisionId = UUID.randomUUID();

        jdbcTemplate.update("""
                INSERT INTO users (id, email, password_hash, display_name)
                VALUES (?, ?, ?, ?)
                """, userId, "maintainer@example.com", "hash", "Maintainer");

        jdbcTemplate.update("""
                INSERT INTO organizations (id, name, slug, created_by)
                VALUES (?, ?, ?, ?)
                """, orgId, "Acme Org", "acme-org", userId);

        jdbcTemplate.update("""
                INSERT INTO projects (id, organization_id, name, slug, created_by)
                VALUES (?, ?, ?, ?, ?)
                """, projectId, orgId, "Core API", "core-api", userId);

        jdbcTemplate.update("""
                INSERT INTO project_repositories (
                    id, organization_id, project_id,
                    github_installation_id, github_repository_id, repository_full_name,
                    is_private, selected_branch, excluded_globs_hash,
                    status, connected_by
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                repoId, orgId, projectId,
                1001L, 2002L, "acme/core-api",
                true, "main", HASH_A,
                "CONNECTED", userId);

        jdbcTemplate.update("""
                INSERT INTO repository_syncs (
                    id, organization_id, project_id, repository_id,
                    sync_mode, trigger_type, branch, target_commit_sha,
                    status, requested_by
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                syncId, orgId, projectId, repoId,
                "FULL", "INITIAL", "main", SHA_A,
                "QUEUED", userId);

        jdbcTemplate.update("""
                INSERT INTO repository_revisions (
                    id, organization_id, project_id, repository_id,
                    created_by_sync_id, generation, branch, commit_sha,
                    excluded_globs_hash, status
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                revisionId, orgId, projectId, repoId,
                syncId, 1L, "main", SHA_A,
                HASH_A, "BUILDING");
    }

    @ParameterizedTest(name = "path={0} accepted={1}")
    @CsvSource({
            "src/main.java, true",
            "src/../secret.txt, false",
            "../secret.txt, false",
            "src/.., false",
            "src/.../file.java, true",
            "/etc/passwd, false"
    })
    void repositoryFilesPathTraversalConstraintMatchesSpecification(String path, boolean accepted) {
        UUID fileId = UUID.randomUUID();

        if (accepted) {
            assertThatCode(() -> insertFile(fileId, revisionId, path))
                    .doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> insertFile(fileId, revisionId, path))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    void repositoryCodeChunksDoesNotDuplicateFileOrRevisionMetadata() {
        List<String> chunkColumns = jdbcTemplate.queryForList("""
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND table_name = 'repository_code_chunks'
                """, String.class);

        assertThat(chunkColumns)
                .doesNotContain("file_path", "language", "is_test_file", "commit_sha")
                .contains("file_id", "revision_id", "symbol_name", "chunk_index",
                        "start_line", "end_line", "content", "content_hash",
                        "embedding_model_id", "dimensions", "embedding", "search_vector");
    }

    @Test
    void chunkSearchVectorUsesAuthoritativeFilePathAndRefreshesOnFilePathUpdate() {
        UUID fileId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();

        insertFile(fileId, revisionId, "src/payments/PaymentService.java");

        jdbcTemplate.update("""
                INSERT INTO repository_code_chunks (
                    id, organization_id, project_id, repository_id, revision_id, file_id,
                    symbol_name, chunk_index, start_line, end_line,
                    content, content_hash
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                chunkId, orgId, projectId, repoId, revisionId, fileId,
                "chargeCustomer", 0, 10, 25,
                "public void chargeCustomer() { /* retry idempotency */ }", HASH_B);

        assertThat(chunkMatchesQuery(chunkId, "PaymentService")).isTrue();
        assertThat(chunkMatchesQuery(chunkId, "payments")).isTrue();
        assertThat(chunkMatchesQuery(chunkId, "chargeCustomer")).isTrue();
        assertThat(chunkMatchesQuery(chunkId, "idempotency")).isTrue();

        jdbcTemplate.update("""
                UPDATE repository_files
                   SET file_path = ?
                 WHERE id = ?
                """, "src/billing/InvoiceService.java", fileId);

        assertThat(chunkMatchesQuery(chunkId, "InvoiceService")).isTrue();
        assertThat(chunkMatchesQuery(chunkId, "billing")).isTrue();
        assertThat(chunkMatchesQuery(chunkId, "PaymentService")).isFalse();
        assertThat(chunkMatchesQuery(chunkId, "payments")).isFalse();
    }

    @Test
    void chunkCompositeForeignKeyRejectsMismatchedRevision() {
        UUID otherRevisionId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO repository_revisions (
                    id, organization_id, project_id, repository_id,
                    created_by_sync_id, generation, branch, commit_sha,
                    excluded_globs_hash, status
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                otherRevisionId, orgId, projectId, repoId,
                syncId, 2L, "main", SHA_B,
                HASH_A, "BUILDING");

        UUID fileId = UUID.randomUUID();
        insertFile(fileId, revisionId, "src/service.java");

        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO repository_code_chunks (
                    id, organization_id, project_id, repository_id, revision_id, file_id,
                    symbol_name, chunk_index, start_line, end_line,
                    content, content_hash
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), orgId, projectId, repoId, otherRevisionId, fileId,
                "run", 0, 1, 5, "class Service {}", HASH_B))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void chunkEmbeddingConstraintRejectsDimensionMismatchAndAllowsNullEmbedding() {
        UUID fileId = UUID.randomUUID();
        insertFile(fileId, revisionId, "src/vector.java");

        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO repository_code_chunks (
                    id, organization_id, project_id, repository_id, revision_id, file_id,
                    chunk_index, start_line, end_line,
                    content, content_hash,
                    embedding_model_id, dimensions, embedding
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::vector)
                """,
                UUID.randomUUID(), orgId, projectId, repoId, revisionId, fileId,
                0, 1, 5, "class Vector {}", HASH_B,
                "sarvam:embeddinggemma-2", 4, "[0.1,0.2,0.3]"))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatCode(() -> jdbcTemplate.update("""
                INSERT INTO repository_code_chunks (
                    id, organization_id, project_id, repository_id, revision_id, file_id,
                    chunk_index, start_line, end_line,
                    content, content_hash
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), orgId, projectId, repoId, revisionId, fileId,
                1, 6, 10, "class LexicalOnly {}", HASH_B))
                .doesNotThrowAnyException();
    }

    @Test
    void partialUniqueActiveRevisionIndexPreventsTwoActiveRevisionsForSameRepository() {
        jdbcTemplate.update("""
                UPDATE repository_revisions
                   SET status = 'ACTIVE',
                       activated_at = clock_timestamp()
                 WHERE id = ?
                """, revisionId);

        UUID secondRevisionId = UUID.randomUUID();
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO repository_revisions (
                    id, organization_id, project_id, repository_id,
                    created_by_sync_id, generation, branch, commit_sha,
                    excluded_globs_hash, status, activated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp())
                """,
                secondRevisionId, orgId, projectId, repoId,
                syncId, 2L, "main", SHA_B,
                HASH_A, "ACTIVE"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insertFile(UUID fileId, UUID targetRevisionId, String filePath) {
        jdbcTemplate.update("""
                INSERT INTO repository_files (
                    id, organization_id, project_id, repository_id, revision_id,
                    file_path, language, is_test_file,
                    content_hash, byte_size, line_count, commit_sha
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                fileId, orgId, projectId, repoId, targetRevisionId,
                filePath, "java", false,
                HASH_A, 128, 12, SHA_A);
    }

    private boolean chunkMatchesQuery(UUID chunkId, String query) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM repository_code_chunks
                WHERE id = ?
                  AND search_vector @@ plainto_tsquery('simple', ?)
                """, Integer.class, chunkId, query);
        return count != null && count == 1;
    }
}
