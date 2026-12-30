package com.neversolvetwice.knowledge.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.neversolvetwice.knowledge.model.EmbeddingResult;
import com.pgvector.PGvector;

@Repository
public class KnowledgeEmbeddingRepository {

    private static final String UPSERT_SQL = """
            INSERT INTO knowledge_embeddings (
                learning_id,
                organization_id,
                project_id,
                revision,
                embedding_model_id,
                dimensions,
                content_hash,
                embedding,
                indexed_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
            ON CONFLICT (learning_id)
            DO UPDATE SET
                organization_id = EXCLUDED.organization_id,
                project_id = EXCLUDED.project_id,
                revision = EXCLUDED.revision,
                embedding_model_id = EXCLUDED.embedding_model_id,
                dimensions = EXCLUDED.dimensions,
                content_hash = EXCLUDED.content_hash,
                embedding = EXCLUDED.embedding,
                indexed_at = CURRENT_TIMESTAMP
            WHERE knowledge_embeddings.revision < EXCLUDED.revision
   OR (
       knowledge_embeddings.revision = EXCLUDED.revision
       AND knowledge_embeddings.embedding_model_id = EXCLUDED.embedding_model_id
       AND knowledge_embeddings.content_hash = EXCLUDED.content_hash
   )
            """;

    private static final String REINDEX_UPSERT_SQL = """
            INSERT INTO knowledge_embeddings (
                learning_id,
                organization_id,
                project_id,
                revision,
                embedding_model_id,
                dimensions,
                content_hash,
                embedding,
                indexed_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
            ON CONFLICT (learning_id)
            DO UPDATE SET
                organization_id = EXCLUDED.organization_id,
                project_id = EXCLUDED.project_id,
                revision = EXCLUDED.revision,
                embedding_model_id = EXCLUDED.embedding_model_id,
                dimensions = EXCLUDED.dimensions,
                content_hash = EXCLUDED.content_hash,
                embedding = EXCLUDED.embedding,
                indexed_at = CURRENT_TIMESTAMP
            WHERE knowledge_embeddings.revision <= EXCLUDED.revision
            """;

    private final JdbcTemplate jdbcTemplate;

    public KnowledgeEmbeddingRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Inserts or updates the current embedding projection.
     *
     * An older revision cannot overwrite a newer revision.
     *
     * @return 1 when the projection was inserted or updated;
     *         0 when an existing newer revision prevented the update.
     */
    public int upsertIfNotOlder(
            UUID learningId,
            UUID organizationId,
            UUID projectId,
            int revision,
            String embeddingModelId,
            int dimensions,
            String contentHash,
            EmbeddingResult embeddingResult) {

        return executeUpsert(
                UPSERT_SQL,
                learningId,
                organizationId,
                projectId,
                revision,
                embeddingModelId,
                dimensions,
                contentHash,
                embeddingResult);
    }

    /**
     * Explicit model-migration re-index upsert.
     *
     * Allows replacing a same-revision embedding with a new embedding model,
     * while still preventing older revisions from overwriting newer ones.
     */
    public int upsertForReindex(
            UUID learningId,
            UUID organizationId,
            UUID projectId,
            int revision,
            String embeddingModelId,
            int dimensions,
            String contentHash,
            EmbeddingResult embeddingResult) {

        return executeUpsert(
                REINDEX_UPSERT_SQL,
                learningId,
                organizationId,
                projectId,
                revision,
                embeddingModelId,
                dimensions,
                contentHash,
                embeddingResult);
    }

    public Optional<Integer> findIndexedRevision(
            UUID learningId,
            UUID organizationId,
            UUID projectId) {

        String sql = """
                SELECT revision
                FROM knowledge_embeddings
                WHERE learning_id = ?
                  AND organization_id = ?
                  AND project_id = ?
                """;

        return jdbcTemplate.query(
                sql,
                statement -> {
                    statement.setObject(1, learningId);
                    statement.setObject(2, organizationId);
                    statement.setObject(3, projectId);
                },
                resultSet -> resultSet.next()
                        ? Optional.of(resultSet.getInt("revision"))
                        : Optional.empty());
    }

    private int executeUpsert(
            String sql,
            UUID learningId,
            UUID organizationId,
            UUID projectId,
            int revision,
            String embeddingModelId,
            int dimensions,
            String contentHash,
            EmbeddingResult embeddingResult) {

        if (learningId == null
                || organizationId == null
                || projectId == null) {
            throw new IllegalArgumentException(
                    "Learning, organization and project IDs are required.");
        }

        if (revision < 1) {
            throw new IllegalArgumentException(
                    "Revision must be at least 1.");
        }

        if (embeddingModelId == null || embeddingModelId.isBlank()) {
            throw new IllegalArgumentException(
                    "Embedding model ID is required.");
        }

        if (dimensions < 1) {
            throw new IllegalArgumentException(
                    "Embedding dimensions must be positive.");
        }

        if (contentHash == null
                || !contentHash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException(
                    "Content hash must be a lowercase SHA-256 hash.");
        }

        if (embeddingResult == null) {
            throw new IllegalArgumentException(
                    "Embedding result is required.");
        }

        if (embeddingResult.dimensions() != dimensions) {
            throw new IllegalArgumentException(
                    "Embedding dimensions do not match the configured dimensions.");
        }

        float[] vectorValues = new float[dimensions];

        for (int i = 0; i < dimensions; i++) {
            double value = embeddingResult.values().get(i);
            float floatValue = (float) value;

            if (!Float.isFinite(floatValue)) {
                throw new IllegalArgumentException(
                        "Embedding contains a value outside the supported vector range.");
            }

            vectorValues[i] = floatValue;
        }

        PGvector vector = new PGvector(vectorValues);

        return jdbcTemplate.execute(
                (ConnectionCallback<Integer>) connection -> {
                    PGvector.registerTypes(connection);

                    try (PreparedStatement statement =
                            connection.prepareStatement(sql)) {

                        statement.setObject(1, learningId);
                        statement.setObject(2, organizationId);
                        statement.setObject(3, projectId);
                        statement.setInt(4, revision);
                        statement.setString(5, embeddingModelId);
                        statement.setInt(6, dimensions);
                        statement.setString(7, contentHash);
                        statement.setObject(8, vector);

                        return statement.executeUpdate();
                    }
                });
    }
}