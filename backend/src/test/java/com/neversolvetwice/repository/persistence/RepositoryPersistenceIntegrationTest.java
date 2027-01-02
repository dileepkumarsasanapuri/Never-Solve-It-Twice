package com.neversolvetwice.repository.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import com.neversolvetwice.repository.domain.ProjectRepository;
import com.neversolvetwice.repository.domain.RepositoryConnectionStatus;
import com.neversolvetwice.repository.domain.RepositoryFile;
import com.neversolvetwice.repository.domain.RepositoryPurgeReason;
import com.neversolvetwice.repository.domain.RepositoryRevision;
import com.neversolvetwice.repository.domain.RepositoryRevisionStatus;
import com.neversolvetwice.repository.domain.RepositorySync;
import com.neversolvetwice.repository.domain.RepositorySyncMode;
import com.neversolvetwice.repository.domain.RepositorySyncStatus;
import com.neversolvetwice.repository.domain.RepositorySyncTrigger;
import com.neversolvetwice.repository.persistence.RepositoryCodeChunkRepository.ActiveCodeChunkMatch;
import com.neversolvetwice.repository.persistence.RepositoryCodeChunkRepository.NewCodeChunk;

@SpringBootTest
@Testcontainers
class RepositoryPersistenceIntegrationTest {

    private static final String SHA_1 = "1".repeat(40);
    private static final String SHA_2 = "2".repeat(40);
    private static final String HASH_EMPTY_GLOBS = "e".repeat(64);
    private static final String HASH_TIGHT_GLOBS = "f".repeat(64);
    private static final String FILE_HASH = "a".repeat(64);
    private static final String CHUNK_HASH = "b".repeat(64);
    private static final long SHARED_GITHUB_REPO_ID = 987654321L;
    private static final long SHARED_INSTALLATION_ID = 555000111L;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg17-trixie")
                    .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("never_solve_it_twice_repo_persistence_test")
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

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ProjectRepositoryJpaRepository projectRepositoryJpa;

    @Autowired
    private RepositorySyncJpaRepository syncJpa;

    @Autowired
    private RepositoryRevisionJpaRepository revisionJpa;

    @Autowired
    private RepositoryFileJpaRepository fileJpa;

    @Autowired
    private RepositoryCodeChunkRepository chunkRepository;

    @Autowired
    private GitHubWebhookDeliveryRepository webhookDeliveryJpa;

    private TransactionTemplate tx;
    private UUID userId;
    private UUID orgId;
    private UUID projectAId;
    private UUID projectBId;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);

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
        projectAId = UUID.randomUUID();
        projectBId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, display_name) VALUES (?, ?, ?, ?)",
                userId, "dev@example.com", "hash", "Dev User");
        jdbcTemplate.update(
                "INSERT INTO organizations (id, name, slug, created_by) VALUES (?, ?, ?, ?)",
                orgId, "Org", "org-slug", userId);
        jdbcTemplate.update(
                "INSERT INTO projects (id, organization_id, name, slug, created_by) VALUES (?, ?, ?, ?, ?)",
                projectAId, orgId, "Project A", "project-a", userId);
        jdbcTemplate.update(
                "INSERT INTO projects (id, organization_id, name, slug, created_by) VALUES (?, ?, ?, ?, ?)",
                projectBId, orgId, "Project B", "project-b", userId);
    }

    @Test
    void sameGithubRepositoryAllowedAcrossProjectsButOnlyOneActiveBindingPerProject() {
        ProjectRepository repoA = projectRepositoryJpa.saveAndFlush(new ProjectRepository(
                orgId, projectAId, SHARED_INSTALLATION_ID, SHARED_GITHUB_REPO_ID,
                "acme/monorepo", true, "main", new String[0], HASH_EMPTY_GLOBS, userId));

        ProjectRepository repoB = projectRepositoryJpa.saveAndFlush(new ProjectRepository(
                orgId, projectBId, SHARED_INSTALLATION_ID, SHARED_GITHUB_REPO_ID,
                "acme/monorepo", true, "release", new String[]{"docs/**"}, HASH_TIGHT_GLOBS, userId));

        assertThat(projectRepositoryJpa.findAllActiveByGithubRepositoryId(SHARED_GITHUB_REPO_ID))
                .extracting(ProjectRepository::getId)
                .containsExactlyInAnyOrder(repoA.getId(), repoB.getId());

        // Second active binding for the same project must fail.
        assertThatThrownBy(() -> projectRepositoryJpa.saveAndFlush(new ProjectRepository(
                orgId, projectAId, SHARED_INSTALLATION_ID, SHARED_GITHUB_REPO_ID + 1,
                "acme/other", true, "main", new String[0], HASH_EMPTY_GLOBS, userId)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void concurrentSkipLockedClaimNeverAssignsSameSyncToTwoWorkers() throws Exception {
        ProjectRepository repo = createRepo(projectAId, "main");
        RepositorySync sync = createQueuedSync(repo, RepositorySyncMode.FULL, SHA_1);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try {
            Future<Optional<UUID>> worker1 = pool.submit(() -> claimConcurrently(ready, go, "worker-1"));
            Future<Optional<UUID>> worker2 = pool.submit(() -> claimConcurrently(ready, go, "worker-2"));

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            Optional<UUID> claim1 = worker1.get(5, TimeUnit.SECONDS);
            Optional<UUID> claim2 = worker2.get(5, TimeUnit.SECONDS);

            assertThat(List.of(claim1.isPresent(), claim2.isPresent()))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(claim1.or(() -> claim2)).contains(sync.getId());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void databaseClockTimestampAdvancesWithinSingleTransaction() {
        Instant[] timestamps = tx.execute(status -> {
            Instant first = projectRepositoryJpa.selectDatabaseClockTimestamp();
            jdbcTemplate.execute("SELECT pg_sleep(0.05)");
            Instant second = projectRepositoryJpa.selectDatabaseClockTimestamp();
            return new Instant[]{first, second};
        });

        assertThat(timestamps).isNotNull();
        assertThat(timestamps[1]).isAfter(timestamps[0]);
    }

    @Test
    void syncDeduplicationAndSingleProcessingConstraintAreEnforced() {
        ProjectRepository repo = createRepo(projectAId, "main");
        RepositorySync first = createQueuedSync(repo, RepositorySyncMode.INCREMENTAL, SHA_1);

        // Duplicate QUEUED sync for same (repository, branch, target_commit_sha) fails.
        assertThatThrownBy(() -> createQueuedSync(repo, RepositorySyncMode.INCREMENTAL, SHA_1))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Claim first sync so it becomes PROCESSING.
        tx.executeWithoutResult(status -> {
            Instant dbNow = projectRepositoryJpa.selectDatabaseClockTimestamp();
            RepositorySync locked = syncJpa.findByIdForUpdate(first.getId()).orElseThrow();
            locked.claim("worker-a", dbNow, dbNow.plus(Duration.ofMinutes(2)));
            syncJpa.saveAndFlush(locked);
        });

        // Second sync for a different SHA can be queued, but cannot become PROCESSING concurrently.
        RepositorySync second = createQueuedSync(repo, RepositorySyncMode.INCREMENTAL, SHA_2);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            Instant dbNow = projectRepositoryJpa.selectDatabaseClockTimestamp();
            RepositorySync locked = syncJpa.findByIdForUpdate(second.getId()).orElseThrow();
            locked.claim("worker-b", dbNow, dbNow.plus(Duration.ofMinutes(2)));
            syncJpa.saveAndFlush(locked);
        })).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void atomicActivationSupersedesOldRevisionAndPreservesHighWaterMarkOnExclusionTightening() {
        ProjectRepository repo = createRepo(projectAId, "main");

        // Build & activate generation 1.
        RepositorySync sync1 = createQueuedSync(repo, RepositorySyncMode.FULL, SHA_1);
        RepositoryRevision rev1 = activateRevisionForTest(repo.getId(), sync1.getId(), null, SHA_1, HASH_EMPTY_GLOBS);

        // Build & activate generation 2 (flushing rev1 -> SUPERSEDED before rev2 -> ACTIVE).
        RepositorySync sync2 = createQueuedSync(repo, RepositorySyncMode.INCREMENTAL, SHA_2);
        RepositoryRevision rev2 = activateRevisionForTest(repo.getId(), sync2.getId(), rev1.getId(), SHA_2, HASH_EMPTY_GLOBS);

        assertThat(revisionJpa.findById(rev1.getId()).orElseThrow().getStatus())
                .isEqualTo(RepositoryRevisionStatus.SUPERSEDED);
        assertThat(revisionJpa.findById(rev2.getId()).orElseThrow().getStatus())
                .isEqualTo(RepositoryRevisionStatus.ACTIVE);

        // Fail-closed exclusion tightening clears active_revision_id WITHOUT resetting last_activated_generation.
        tx.executeWithoutResult(status -> {
            Instant dbNow = projectRepositoryJpa.selectDatabaseClockTimestamp();
            ProjectRepository lockedRepo = projectRepositoryJpa.findByIdForUpdate(repo.getId()).orElseThrow();
            RepositoryRevision active = revisionJpa.findByIdForUpdate(rev2.getId()).orElseThrow();

            lockedRepo.updateExclusions(new String[]{"secrets/**"}, HASH_TIGHT_GLOBS, true);
            active.requestPurge(RepositoryPurgeReason.EXCLUSIONS_TIGHTENED, dbNow);

            projectRepositoryJpa.saveAndFlush(lockedRepo);
            revisionJpa.saveAndFlush(active);
        });

        ProjectRepository afterTighten = projectRepositoryJpa.findById(repo.getId()).orElseThrow();
        assertThat(afterTighten.getActiveRevisionId()).isNull();
        assertThat(afterTighten.getLastActivatedGeneration()).isEqualTo(2L);
        assertThat(afterTighten.getExcludedGlobsHash()).isEqualTo(HASH_TIGHT_GLOBS);

        // Stale generation (<= high-water mark) cannot be activated.
        assertThatThrownBy(() -> afterTighten.activateRevision(
                rev1.getId(), 2L, SHA_2, Instant.now()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void activeRevisionRetrievalIsolatesProjectsAndEmbeddingModelsAndSupportsHyphenatedPaths() {
        ProjectRepository repoA = createRepo(projectAId, "main");
        RepositorySync syncA1 = createQueuedSync(repoA, RepositorySyncMode.FULL, SHA_1);
        RepositoryRevision revA1 = buildRevision(repoA.getId(), syncA1.getId(), null, SHA_1, HASH_EMPTY_GLOBS, "model-a", 3);

        RepositoryFile fileA = fileJpa.saveAndFlush(new RepositoryFile(
                orgId, projectAId, repoA.getId(), revA1.getId(),
                "src/payment-gateway/webhook_handler.java", "java", false,
                FILE_HASH, null, 250, 20, SHA_1));

        chunkRepository.insertChunk(new NewCodeChunk(
                null, orgId, projectAId, repoA.getId(), revA1.getId(), fileA.getId(),
                "handleWebhook", 0, 1, 20,
                "public void handleWebhook() { verifySignature(); }", CHUNK_HASH,
                "model-a", new float[]{1.0f, 0.0f, 0.0f}));

        // Before activation, BUILDING revision must NOT be returned.
        assertThat(chunkRepository.searchLexicalActive(orgId, projectAId, "webhook", 5)).isEmpty();
        assertThat(chunkRepository.searchHybridActive(orgId, projectAId, "model-a", 3, "webhook", new float[]{1f, 0f, 0f}, 5)).isEmpty();

        // Activate revA1.
        tx.executeWithoutResult(status -> {
            Instant dbNow = projectRepositoryJpa.selectDatabaseClockTimestamp();
            ProjectRepository lockedRepo = projectRepositoryJpa.findByIdForUpdate(repoA.getId()).orElseThrow();
            RepositoryRevision lockedRev = revisionJpa.findByIdForUpdate(revA1.getId()).orElseThrow();
            lockedRev.activate(dbNow);
            revisionJpa.saveAndFlush(lockedRev);
            lockedRepo.activateRevision(lockedRev.getId(), lockedRev.getGeneration(), SHA_1, dbNow);
            projectRepositoryJpa.saveAndFlush(lockedRepo);
        });

        // Hyphenated path tokens must stay separated (translate uses 4 spaces for 4 chars '/._-').
        List<ActiveCodeChunkMatch> hyphenMatches =
                chunkRepository.searchLexicalActive(orgId, projectAId, "payment gateway", 5);
        assertThat(hyphenMatches).hasSize(1);
        assertThat(hyphenMatches.getFirst().filePath()).isEqualTo("src/payment-gateway/webhook_handler.java");
        assertThat(hyphenMatches.getFirst().commitSha()).isEqualTo(SHA_1);

        // Embedding model isolation: querying with a different model returns zero rows.
        assertThat(chunkRepository.searchHybridActive(
                orgId, projectAId, "model-a", 3, "webhook", new float[]{1f, 0f, 0f}, 5))
                .hasSize(1);
        assertThat(chunkRepository.searchHybridActive(
                orgId, projectAId, "model-b", 3, "webhook", new float[]{1f, 0f, 0f}, 5))
                .isEmpty();

        // Project B sharing the exact same GitHub repository ID cannot see Project A's chunks.
        createRepo(projectBId, "main");
        assertThat(chunkRepository.searchLexicalActive(orgId, projectBId, "webhook", 5)).isEmpty();

        // Copy-forward into generation 2 preserves vectors without mutating generation 1.
        RepositorySync syncA2 = createQueuedSync(repoA, RepositorySyncMode.INCREMENTAL, SHA_2);
        RepositoryRevision revA2 = buildRevision(repoA.getId(), syncA2.getId(), revA1.getId(), SHA_2, HASH_EMPTY_GLOBS, "model-a", 3);
        RepositoryFile copiedFile = fileJpa.saveAndFlush(new RepositoryFile(
                orgId, projectAId, repoA.getId(), revA2.getId(),
                fileA.getFilePath(), fileA.getLanguage(), fileA.isTestFile(),
                fileA.getContentHash(), fileA.getGitBlobSha(), fileA.getByteSize(), fileA.getLineCount(), SHA_1));
        int copiedChunks = chunkRepository.copyChunksForwardForFile(
                orgId, projectAId, repoA.getId(),
                revA1.getId(), fileA.getId(),
                revA2.getId(), copiedFile.getId(),
                true);
        assertThat(copiedChunks).isEqualTo(1);
        assertThat(chunkRepository.countByRevisionId(revA2.getId())).isEqualTo(1L);
    }

    @Test
    void disconnectAllowsNullActorAndBatchedPurgePreservesRevisionTombstones() {
        ProjectRepository repo = createRepo(projectAId, "main");
        RepositorySync sync = createQueuedSync(repo, RepositorySyncMode.FULL, SHA_1);
        RepositoryRevision rev = buildRevision(repo.getId(), sync.getId(), null, SHA_1, HASH_EMPTY_GLOBS, null, null);
        RepositoryFile file = fileJpa.saveAndFlush(new RepositoryFile(
                orgId, projectAId, repo.getId(), rev.getId(),
                "src/app.py", "python", false, FILE_HASH, null, 100, 10, SHA_1));
        chunkRepository.insertChunk(new NewCodeChunk(
                null, orgId, projectAId, repo.getId(), rev.getId(), file.getId(),
                "main", 0, 1, 10, "def main(): pass", CHUNK_HASH, null, null));

        tx.executeWithoutResult(status -> {
            Instant dbNow = projectRepositoryJpa.selectDatabaseClockTimestamp();
            ProjectRepository lockedRepo = projectRepositoryJpa.findByIdForUpdate(repo.getId()).orElseThrow();
            RepositoryRevision lockedRev = revisionJpa.findByIdForUpdate(rev.getId()).orElseThrow();
            lockedRev.activate(dbNow);
            revisionJpa.saveAndFlush(lockedRev);
            lockedRepo.activateRevision(lockedRev.getId(), lockedRev.getGeneration(), SHA_1, dbNow);
            projectRepositoryJpa.saveAndFlush(lockedRepo);
        });

        // Disconnect with NULL disconnected_by (simulating GitHub installation delete webhook).
        tx.executeWithoutResult(status -> {
            Instant dbNow = projectRepositoryJpa.selectDatabaseClockTimestamp();
            ProjectRepository lockedRepo = projectRepositoryJpa.findByIdForUpdate(repo.getId()).orElseThrow();
            RepositoryRevision active = revisionJpa.findByIdForUpdate(rev.getId()).orElseThrow();

            lockedRepo.disconnect(null, dbNow);
            active.requestPurge(RepositoryPurgeReason.DISCONNECTED, dbNow);
            projectRepositoryJpa.saveAndFlush(lockedRepo);
            revisionJpa.saveAndFlush(active);
            syncJpa.cancelQueuedByRepositoryId(repo.getId(), "DISCONNECTED", "Repository binding disconnected.");
        });

        assertThat(projectRepositoryJpa.findById(repo.getId()).orElseThrow().getStatus())
                .isEqualTo(RepositoryConnectionStatus.DISCONNECTED);
        assertThat(syncJpa.findById(sync.getId()).orElseThrow().getStatus())
                .isEqualTo(RepositorySyncStatus.CANCELLED);
        assertThat(chunkRepository.searchLexicalActive(orgId, projectAId, "main", 5)).isEmpty();

        // Batched file deletion cascades chunks while retaining PURGED tombstone row.
        tx.executeWithoutResult(status -> {
            List<RepositoryRevision> eligible = revisionJpa.findNextEligibleForCleanup(15, 10);
            assertThat(eligible).extracting(RepositoryRevision::getId).contains(rev.getId());

            int deleted = fileJpa.deleteBatchByRevisionId(rev.getId(), 500);
            assertThat(deleted).isEqualTo(1);
            assertThat(chunkRepository.countByRevisionId(rev.getId())).isZero();

            RepositoryRevision lockedRev = revisionJpa.findByIdForUpdate(rev.getId()).orElseThrow();
            lockedRev.markPurged(projectRepositoryJpa.selectDatabaseClockTimestamp());
            revisionJpa.saveAndFlush(lockedRev);
        });

        RepositoryRevision tombstoned = revisionJpa.findById(rev.getId()).orElseThrow();
        assertThat(tombstoned.getStatus()).isEqualTo(RepositoryRevisionStatus.PURGED);
        assertThat(tombstoned.getPurgeReason()).isEqualTo(RepositoryPurgeReason.DISCONNECTED);
    }

    @Test
    void webhookDeliveryIdempotencyAndExpiryPruningWorkAsExpected() {
        UUID deliveryId = UUID.randomUUID();
        UUID expiredId = UUID.randomUUID();
        Instant now = Instant.now();

        tx.executeWithoutResult(status -> {
            assertThat(webhookDeliveryJpa.insertIfAbsent(
                    deliveryId, "push", SHARED_GITHUB_REPO_ID, now.minusSeconds(60), now.plusSeconds(3600)))
                    .isEqualTo(1);
            assertThat(webhookDeliveryJpa.insertIfAbsent(
                    deliveryId, "push", SHARED_GITHUB_REPO_ID, now, now.plusSeconds(3600)))
                    .isZero();

            webhookDeliveryJpa.insertIfAbsent(
                    expiredId, "push", SHARED_GITHUB_REPO_ID, now.minusSeconds(7200), now.minusSeconds(60));

            assertThat(webhookDeliveryJpa.deleteExpiredBefore(now)).isEqualTo(1);
        });

        assertThat(webhookDeliveryJpa.findById(deliveryId)).isPresent();
        assertThat(webhookDeliveryJpa.findById(expiredId)).isEmpty();
    }

    private ProjectRepository createRepo(UUID projectId, String branch) {
        return projectRepositoryJpa.saveAndFlush(new ProjectRepository(
                orgId, projectId, SHARED_INSTALLATION_ID, SHARED_GITHUB_REPO_ID,
                "acme/monorepo", true, branch, new String[0], HASH_EMPTY_GLOBS, userId));
    }

    private RepositorySync createQueuedSync(
            ProjectRepository repo,
            RepositorySyncMode mode,
            String targetSha) {

        return syncJpa.saveAndFlush(new RepositorySync(
                orgId, repo.getProjectId(), repo.getId(),
                mode, RepositorySyncTrigger.MANUAL, repo.getSelectedBranch(),
                null, targetSha, userId, Instant.now().minusSeconds(5)));
    }

    private RepositoryRevision buildRevision(
            UUID repoId,
            UUID syncId,
            UUID parentRevisionId,
            String commitSha,
            String globsHash,
            String embeddingModelId,
            Integer embeddingDimensions) {

        return tx.execute(status -> {
            ProjectRepository lockedRepo = projectRepositoryJpa.findByIdForUpdate(repoId).orElseThrow();
            long gen = lockedRepo.allocateNextGeneration();
            projectRepositoryJpa.saveAndFlush(lockedRepo);
            return revisionJpa.saveAndFlush(new RepositoryRevision(
                    orgId, lockedRepo.getProjectId(), repoId, syncId, parentRevisionId,
                    gen, lockedRepo.getSelectedBranch(), commitSha, globsHash,
                    embeddingModelId, embeddingDimensions));
        });
    }

    private RepositoryRevision activateRevisionForTest(
            UUID repoId,
            UUID syncId,
            UUID parentRevisionId,
            String commitSha,
            String globsHash) {

        RepositoryRevision rev = buildRevision(repoId, syncId, parentRevisionId, commitSha, globsHash, null, null);
        return tx.execute(status -> {
            Instant dbNow = projectRepositoryJpa.selectDatabaseClockTimestamp();
            ProjectRepository lockedRepo = projectRepositoryJpa.findByIdForUpdate(repoId).orElseThrow();
            RepositorySync lockedSync = syncJpa.findByIdForUpdate(syncId).orElseThrow();
            lockedSync.claim("worker-test", dbNow, dbNow.plus(Duration.ofMinutes(2)));
            syncJpa.saveAndFlush(lockedSync);

            if (lockedRepo.getActiveRevisionId() != null) {
                RepositoryRevision oldActive = revisionJpa.findByIdForUpdate(lockedRepo.getActiveRevisionId())
                        .orElseThrow();
                oldActive.supersede(dbNow);
                // Flush old ACTIVE -> SUPERSEDED BEFORE activating the new row.
                revisionJpa.saveAndFlush(oldActive);
            }

            RepositoryRevision lockedRev = revisionJpa.findByIdForUpdate(rev.getId()).orElseThrow();
            lockedRev.activate(dbNow);
            revisionJpa.saveAndFlush(lockedRev);

            lockedRepo.activateRevision(lockedRev.getId(), lockedRev.getGeneration(), commitSha, dbNow);
            projectRepositoryJpa.saveAndFlush(lockedRepo);

            lockedSync.complete("worker-test", dbNow);
            syncJpa.saveAndFlush(lockedSync);
            return lockedRev;
        });
    }

    private Optional<UUID> claimConcurrently(
            CountDownLatch ready,
            CountDownLatch go,
            String owner) throws InterruptedException {

        ready.countDown();
        go.await(5, TimeUnit.SECONDS);

        return tx.execute(status -> {
            Optional<RepositorySync> next = syncJpa.findNextClaimableForUpdateSkipLocked();
            if (next.isEmpty()) {
                return Optional.empty();
            }
            Instant dbNow = projectRepositoryJpa.selectDatabaseClockTimestamp();
            RepositorySync sync = next.get();
            sync.claim(owner, dbNow, dbNow.plus(Duration.ofMinutes(2)));
            syncJpa.saveAndFlush(sync);
            return Optional.of(sync.getId());
        });
    }
}
