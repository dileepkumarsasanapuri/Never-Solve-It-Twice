package com.neversolvetwice.repository.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.neversolvetwice.repository.domain.ProjectRepository;
import com.neversolvetwice.repository.domain.RepositoryConnectionStatus;

import jakarta.persistence.LockModeType;

public interface ProjectRepositoryJpaRepository extends JpaRepository<ProjectRepository, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM ProjectRepository r
            WHERE r.id = :repositoryId
            """)
    Optional<ProjectRepository> findByIdForUpdate(@Param("repositoryId") UUID repositoryId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM ProjectRepository r
            WHERE r.id = :repositoryId
              AND r.projectId = :projectId
              AND r.organizationId = :organizationId
            """)
    Optional<ProjectRepository> findByIdAndProjectIdAndOrganizationIdForUpdate(
            @Param("repositoryId") UUID repositoryId,
            @Param("projectId") UUID projectId,
            @Param("organizationId") UUID organizationId);

    @Query("""
            SELECT r
            FROM ProjectRepository r
            WHERE r.organizationId = :organizationId
              AND r.projectId = :projectId
              AND r.status <> com.neversolvetwice.repository.domain.RepositoryConnectionStatus.DISCONNECTED
            """)
    Optional<ProjectRepository> findActiveByOrganizationIdAndProjectId(
            @Param("organizationId") UUID organizationId,
            @Param("projectId") UUID projectId);

    @Query("""
            SELECT r
            FROM ProjectRepository r
            WHERE r.githubRepositoryId = :githubRepositoryId
              AND r.status <> com.neversolvetwice.repository.domain.RepositoryConnectionStatus.DISCONNECTED
            """)
    List<ProjectRepository> findAllActiveByGithubRepositoryId(
            @Param("githubRepositoryId") long githubRepositoryId);

    @Query("""
            SELECT r
            FROM ProjectRepository r
            WHERE r.githubInstallationId = :installationId
              AND r.status <> com.neversolvetwice.repository.domain.RepositoryConnectionStatus.DISCONNECTED
            """)
    List<ProjectRepository> findAllActiveByGithubInstallationId(
            @Param("installationId") long installationId);

    boolean existsByGithubInstallationIdAndStatusNot(
            long githubInstallationId,
            RepositoryConnectionStatus excludedStatus);

    /**
     * Returns PostgreSQL's live wall-clock time when evaluated (unlike
     * CURRENT_TIMESTAMP, which is fixed at transaction start).
     * Call this AFTER acquiring row locks for lease-expiry fencing.
     */
    @Query(value = "SELECT clock_timestamp()", nativeQuery = true)
    Instant selectDatabaseClockTimestamp();
}
