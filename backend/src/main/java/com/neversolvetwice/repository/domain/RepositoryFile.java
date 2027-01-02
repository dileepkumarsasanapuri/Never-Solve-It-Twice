package com.neversolvetwice.repository.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "repository_files")
public class RepositoryFile {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "repository_id", nullable = false, updatable = false)
    private UUID repositoryId;

    @Column(name = "revision_id", nullable = false, updatable = false)
    private UUID revisionId;

    @Column(name = "file_path", nullable = false, length = 1024)
    private String filePath;

    @Column(name = "language", length = 50)
    private String language;

    @Column(name = "is_test_file", nullable = false)
    private boolean testFile;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "git_blob_sha", length = 40)
    private String gitBlobSha;

    @Column(name = "byte_size", nullable = false)
    private int byteSize;

    @Column(name = "line_count", nullable = false)
    private int lineCount;

    @Column(name = "commit_sha", nullable = false, length = 40)
    private String commitSha;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RepositoryFile() {
        // Required by JPA.
    }

    public RepositoryFile(
            UUID organizationId,
            UUID projectId,
            UUID repositoryId,
            UUID revisionId,
            String filePath,
            String language,
            boolean testFile,
            String contentHash,
            String gitBlobSha,
            int byteSize,
            int lineCount,
            String commitSha) {

        this.organizationId = Objects.requireNonNull(organizationId, "Organization ID is required.");
        this.projectId = Objects.requireNonNull(projectId, "Project ID is required.");
        this.repositoryId = Objects.requireNonNull(repositoryId, "Repository ID is required.");
        this.revisionId = Objects.requireNonNull(revisionId, "Revision ID is required.");

        if (filePath == null || filePath.isBlank() || filePath.length() > 1024) {
            throw new IllegalArgumentException("File path must be between 1 and 1024 characters.");
        }
        if (contentHash == null || !contentHash.matches("^[0-9a-f]{64}$")) {
            throw new IllegalArgumentException("Content hash must be a 64-character lowercase SHA-256 hex digest.");
        }
        if (gitBlobSha != null && !gitBlobSha.matches("^[0-9a-f]{40}$")) {
            throw new IllegalArgumentException("Git blob SHA must be a 40-character lowercase hex SHA.");
        }
        if (byteSize < 0 || lineCount < 0) {
            throw new IllegalArgumentException("Byte size and line count cannot be negative.");
        }
        if (commitSha == null || !commitSha.matches("^[0-9a-f]{40}$")) {
            throw new IllegalArgumentException("Commit SHA must be a 40-character lowercase hex SHA.");
        }

        this.filePath = filePath;
        this.language = (language == null || language.isBlank()) ? null : language.trim();
        this.testFile = testFile;
        this.contentHash = contentHash;
        this.gitBlobSha = gitBlobSha;
        this.byteSize = byteSize;
        this.lineCount = lineCount;
        this.commitSha = commitSha;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public UUID getRepositoryId() {
        return repositoryId;
    }

    public UUID getRevisionId() {
        return revisionId;
    }

    public String getFilePath() {
        return filePath;
    }

    public String getLanguage() {
        return language;
    }

    public boolean isTestFile() {
        return testFile;
    }

    public String getContentHash() {
        return contentHash;
    }

    public String getGitBlobSha() {
        return gitBlobSha;
    }

    public int getByteSize() {
        return byteSize;
    }

    public int getLineCount() {
        return lineCount;
    }

    public String getCommitSha() {
        return commitSha;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
