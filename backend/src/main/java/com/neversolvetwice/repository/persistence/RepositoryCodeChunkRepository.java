package com.neversolvetwice.repository.persistence;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.pgvector.PGvector;

@Repository
public class RepositoryCodeChunkRepository {

    private static final String INSERT_SQL = """
            INSERT INTO repository_code_chunks (
                id,
                organization_id,
                project_id,
                repository_id,
                revision_id,
                file_id,
                symbol_name,
                chunk_index,
                start_line,
                end_line,
                content,
                content_hash,
                embedding_model_id,
                dimensions,
                embedding
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String COPY_FORWARD_SQL = """
            INSERT INTO repository_code_chunks (
                id,
                organization_id,
                project_id,
                repository_id,
                revision_id,
                file_id,
                symbol_name,
                chunk_index,
                start_line,
                end_line,
                content,
                content_hash,
                embedding_model_id,
                dimensions,
                embedding
            )
            SELECT
                gen_random_uuid(),
                c.organization_id,
                c.project_id,
                c.repository_id,
                ?,
                ?,
                c.symbol_name,
                c.chunk_index,
                c.start_line,
                c.end_line,
                c.content,
                c.content_hash,
                CASE WHEN ? THEN c.embedding_model_id ELSE NULL END,
                CASE WHEN ? THEN c.dimensions ELSE NULL END,
                CASE WHEN ? THEN c.embedding ELSE NULL END
            FROM repository_code_chunks c
            WHERE c.file_id = ?
              AND c.revision_id = ?
              AND c.repository_id = ?
              AND c.project_id = ?
              AND c.organization_id = ?
            """;

    private static final String ACTIVE_FROM_JOIN = """
            FROM project_repositories r
            JOIN repository_revisions rev
              ON rev.id = r.active_revision_id
             AND rev.repository_id = r.id
             AND rev.project_id = r.project_id
             AND rev.organization_id = r.organization_id
             AND rev.status = 'ACTIVE'
            JOIN repository_code_chunks c
              ON c.revision_id = rev.id
             AND c.repository_id = r.id
             AND c.project_id = r.project_id
             AND c.organization_id = r.organization_id
            JOIN repository_files f
              ON f.id = c.file_id
             AND f.revision_id = c.revision_id
             AND f.repository_id = c.repository_id
             AND f.project_id = c.project_id
             AND f.organization_id = c.organization_id
            WHERE r.organization_id = ?
              AND r.project_id = ?
              AND r.status <> 'DISCONNECTED'
            """;

    private final JdbcTemplate jdbcTemplate;

    public RepositoryCodeChunkRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insertChunk(NewCodeChunk chunk) {
        Objects.requireNonNull(chunk, "Chunk is required.");
        batchInsertChunks(List.of(chunk));
    }

    public int[] batchInsertChunks(List<NewCodeChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return new int[0];
        }

        return jdbcTemplate.execute((ConnectionCallback<int[]>) connection -> {
            PGvector.registerTypes(connection);

            try (PreparedStatement statement = connection.prepareStatement(INSERT_SQL)) {
                for (NewCodeChunk chunk : chunks) {
                    bindChunk(statement, chunk);
                    statement.addBatch();
                }
                return statement.executeBatch();
            }
        });
    }

    /**
     * Copies all chunks from a parent revision's file row into a new revision's
     * file row without mutating the parent revision. Preserves existing vectors
     * only when {@code preserveEmbeddings} is {@code true}.
     */
    public int copyChunksForwardForFile(
            UUID organizationId,
            UUID projectId,
            UUID repositoryId,
            UUID parentRevisionId,
            UUID parentFileId,
            UUID targetRevisionId,
            UUID targetFileId,
            boolean preserveEmbeddings) {

        return jdbcTemplate.update(
                COPY_FORWARD_SQL,
                targetRevisionId,
                targetFileId,
                preserveEmbeddings,
                preserveEmbeddings,
                preserveEmbeddings,
                parentFileId,
                parentRevisionId,
                repositoryId,
                projectId,
                organizationId);
    }

    public long countByRevisionId(UUID revisionId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM repository_code_chunks WHERE revision_id = ?",
                Long.class,
                revisionId);
        return count == null ? 0L : count;
    }

    public List<ActiveCodeChunkMatch> searchLexicalActive(
            UUID organizationId,
            UUID projectId,
            String query,
            int limit) {

        validateSearchArgs(organizationId, projectId, query, limit);

        String sql = """
                SELECT
                    c.id AS chunk_id,
                    r.repository_full_name,
                    rev.branch,
                    rev.commit_sha,
                    f.file_path,
                    f.language,
                    f.is_test_file,
                    c.symbol_name,
                    c.start_line,
                    c.end_line,
                    c.content,
                    ts_rank(c.search_vector, websearch_to_tsquery('simple', ?)) AS score
                """ + ACTIVE_FROM_JOIN + """
                  AND c.search_vector @@ websearch_to_tsquery('simple', ?)
                ORDER BY score DESC, f.file_path ASC, c.chunk_index ASC
                LIMIT ?
                """;

        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> mapMatch(rs),
                query.trim(),
                organizationId,
                projectId,
                query.trim(),
                limit);
    }

    /**
     * Hybrid search strictly over the project's ACTIVE revision and strictly
     * filtered to matching {@code embedding_model_id} and {@code dimensions}.
     */
    public List<ActiveCodeChunkMatch> searchHybridActive(
            UUID organizationId,
            UUID projectId,
            String embeddingModelId,
            int dimensions,
            String query,
            float[] queryEmbedding,
            int limit) {

        validateSearchArgs(organizationId, projectId, query, limit);

        if (embeddingModelId == null || embeddingModelId.isBlank()) {
            throw new IllegalArgumentException("Embedding model ID is required.");
        }
        if (dimensions <= 0 || queryEmbedding == null || queryEmbedding.length != dimensions) {
            throw new IllegalArgumentException("Query embedding dimensions do not match.");
        }

        PGvector queryVector = new PGvector(queryEmbedding);

        String sql = """
                SELECT
                    c.id AS chunk_id,
                    r.repository_full_name,
                    rev.branch,
                    rev.commit_sha,
                    f.file_path,
                    f.language,
                    f.is_test_file,
                    c.symbol_name,
                    c.start_line,
                    c.end_line,
                    c.content,
                    (
                        0.70 * (1.0 - (c.embedding <=> ?::vector))
                        +
                        0.30 * (
                            ts_rank(c.search_vector, websearch_to_tsquery('simple', ?))
                            / (1.0 + ts_rank(c.search_vector, websearch_to_tsquery('simple', ?)))
                        )
                    ) AS score
                """ + ACTIVE_FROM_JOIN + """
                  AND c.embedding IS NOT NULL
                  AND c.embedding_model_id = ?
                  AND c.dimensions = ?
                ORDER BY score DESC, f.file_path ASC, c.chunk_index ASC
                LIMIT ?
                """;

        return jdbcTemplate.execute((ConnectionCallback<List<ActiveCodeChunkMatch>>) connection -> {
            PGvector.registerTypes(connection);

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setObject(1, queryVector);
                statement.setString(2, query.trim());
                statement.setString(3, query.trim());
                statement.setObject(4, organizationId);
                statement.setObject(5, projectId);
                statement.setString(6, embeddingModelId.trim());
                statement.setInt(7, dimensions);
                statement.setInt(8, limit);

                try (ResultSet rs = statement.executeQuery()) {
                    List<ActiveCodeChunkMatch> results = new ArrayList<>();
                    while (rs.next()) {
                        results.add(mapMatch(rs));
                    }
                    return results;
                }
            }
        });
    }

    private void bindChunk(PreparedStatement statement, NewCodeChunk chunk) throws SQLException {
        UUID id = chunk.id() == null ? UUID.randomUUID() : chunk.id();
        statement.setObject(1, id);
        statement.setObject(2, chunk.organizationId());
        statement.setObject(3, chunk.projectId());
        statement.setObject(4, chunk.repositoryId());
        statement.setObject(5, chunk.revisionId());
        statement.setObject(6, chunk.fileId());
        if (chunk.symbolName() == null) {
            statement.setNull(7, Types.VARCHAR);
        } else {
            statement.setString(7, chunk.symbolName());
        }
        statement.setInt(8, chunk.chunkIndex());
        statement.setInt(9, chunk.startLine());
        statement.setInt(10, chunk.endLine());
        statement.setString(11, chunk.content());
        statement.setString(12, chunk.contentHash());

        if (chunk.embedding() == null) {
            statement.setNull(13, Types.VARCHAR);
            statement.setNull(14, Types.INTEGER);
            statement.setNull(15, Types.OTHER);
        } else {
            if (chunk.embeddingModelId() == null || chunk.embeddingModelId().isBlank()) {
                throw new IllegalArgumentException("Embedding model ID is required when embedding is present.");
            }
            statement.setString(13, chunk.embeddingModelId().trim());
            statement.setInt(14, chunk.embedding().length);
            statement.setObject(15, new PGvector(chunk.embedding()));
        }
    }

    private ActiveCodeChunkMatch mapMatch(ResultSet rs) throws SQLException {
        return new ActiveCodeChunkMatch(
                rs.getObject("chunk_id", UUID.class),
                rs.getString("repository_full_name"),
                rs.getString("branch"),
                rs.getString("commit_sha"),
                rs.getString("file_path"),
                rs.getString("language"),
                rs.getBoolean("is_test_file"),
                rs.getString("symbol_name"),
                rs.getInt("start_line"),
                rs.getInt("end_line"),
                rs.getString("content"),
                rs.getDouble("score"));
    }

    private void validateSearchArgs(
            UUID organizationId,
            UUID projectId,
            String query,
            int limit) {

        Objects.requireNonNull(organizationId, "Organization ID is required.");
        Objects.requireNonNull(projectId, "Project ID is required.");
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Search query must not be blank.");
        }
        if (limit < 1) {
            throw new IllegalArgumentException("Search limit must be at least 1.");
        }
    }

    public record NewCodeChunk(
            UUID id,
            UUID organizationId,
            UUID projectId,
            UUID repositoryId,
            UUID revisionId,
            UUID fileId,
            String symbolName,
            int chunkIndex,
            int startLine,
            int endLine,
            String content,
            String contentHash,
            String embeddingModelId,
            float[] embedding) {

        public NewCodeChunk {
            Objects.requireNonNull(organizationId, "Organization ID is required.");
            Objects.requireNonNull(projectId, "Project ID is required.");
            Objects.requireNonNull(repositoryId, "Repository ID is required.");
            Objects.requireNonNull(revisionId, "Revision ID is required.");
            Objects.requireNonNull(fileId, "File ID is required.");
            if (chunkIndex < 0) {
                throw new IllegalArgumentException("Chunk index cannot be negative.");
            }
            if (startLine < 1 || endLine < startLine) {
                throw new IllegalArgumentException("Invalid chunk line range.");
            }
            if (content == null || content.isEmpty()) {
                throw new IllegalArgumentException("Chunk content cannot be empty.");
            }
            if (contentHash == null || !contentHash.matches("^[0-9a-f]{64}$")) {
                throw new IllegalArgumentException("Content hash must be a 64-character lowercase SHA-256 hex digest.");
            }
            if (embedding != null) {
                for (float v : embedding) {
                    if (!Float.isFinite(v)) {
                        throw new IllegalArgumentException("Embedding values must be finite.");
                    }
                }
                embedding = embedding.clone();
            }
        }
    }

    public record ActiveCodeChunkMatch(
            UUID chunkId,
            String repositoryFullName,
            String branch,
            String commitSha,
            String filePath,
            String language,
            boolean testFile,
            String symbolName,
            int startLine,
            int endLine,
            String content,
            double score) {
    }
}
