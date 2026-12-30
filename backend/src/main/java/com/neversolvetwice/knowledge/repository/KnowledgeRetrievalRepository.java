package com.neversolvetwice.knowledge.repository;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.neversolvetwice.knowledge.dto.KnowledgeSearchResult;
import com.pgvector.PGvector;

@Repository
public class KnowledgeRetrievalRepository {

    private static final String BASE_FROM_WHERE = """
            FROM learning_proposals p
            JOIN knowledge_embeddings e
                ON e.learning_id = p.id
               AND e.organization_id = p.organization_id
               AND e.project_id = p.project_id
            WHERE p.organization_id = ?
              AND p.project_id = ?
              AND p.lifecycle_status = 'APPROVED'
              AND p.indexing_status = 'INDEXED'
              AND p.revision = p.approved_revision
              AND e.revision = p.revision
              AND p.revoked_at IS NULL
              AND p.superseded_by_learning_id IS NULL
            """;

    private static final String TEXT_CONTENT = "p.search_vector";

    private static final int MAX_LEXICAL_TERMS = 24;

    private static final double MIN_HYBRID_RELEVANCE = 0.25;

    private static final Pattern INVESTIGATION_LABEL_PREFIX = Pattern.compile(
            "(?im)^\\s*(?:title|description|component|error signature|environment|affected version)\\s*:\\s*");

    private static final Pattern LEXICAL_TOKEN = Pattern.compile(
            "[A-Za-z0-9]+(?:[._-][A-Za-z0-9]+)*");

    private static final Set<String> LEXICAL_STOPWORDS = Set.of(
            "the", "and", "for", "with", "from", "that", "this", "was",
            "are", "not", "has", "have", "during", "into", "when", "where",
            "while", "will", "does", "did", "can", "could", "should",
            "would", "may", "might", "about", "after", "before", "being",
            "been", "also", "only", "than", "then", "they", "them",
            "their", "there", "what", "which", "who", "or", "in", "on",
            "at", "to", "of", "is", "it", "by", "as", "an", "be", "no");

    private final JdbcTemplate jdbcTemplate;

    public KnowledgeRetrievalRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Page<KnowledgeSearchResult> browse(
            UUID organizationId,
            UUID projectId,
            String component,
            String tag,
            Pageable pageable) {

        StringBuilder where = new StringBuilder(BASE_FROM_WHERE);
        List<Object> parameters = new ArrayList<>();

        parameters.add(organizationId);
        parameters.add(projectId);

        appendFilters(where, parameters, component, tag);

        String countSql = "SELECT COUNT(*) " + where;

        String contentSql = """
                SELECT
                    p.id,
                    p.revision,
                    p.problem,
                    p.symptoms,
                    p.component,
                    p.root_cause,
                    p.resolution_steps,
                    p.preconditions,
                    p.affected_versions,
                    p.verification,
                    p.limitations,
                    p.rollback,
                    p.tags,
                    e.indexed_at
                """ + where + """
                ORDER BY e.indexed_at DESC, p.id ASC
                LIMIT ? OFFSET ?
                """;

        return executePage(
                countSql,
                new ArrayList<>(parameters),
                contentSql,
                parameters,
                pageable,
                null);
    }

    public Page<KnowledgeSearchResult> search(
            UUID organizationId,
            UUID projectId,
            String component,
            String tag,
            String embeddingModelId,
            int dimensions,
            String query,
            float[] queryEmbedding,
            Pageable pageable) {

        return searchWithComponentBoost(
                organizationId,
                projectId,
                component,
                null,
                tag,
                embeddingModelId,
                dimensions,
                query,
                queryEmbedding,
                pageable);
    }

    public Page<KnowledgeSearchResult> searchWithComponentBoost(
            UUID organizationId,
            UUID projectId,
            String component,
            String preferredComponent,
            String tag,
            String embeddingModelId,
            int dimensions,
            String query,
            float[] queryEmbedding,
            Pageable pageable) {

        if (embeddingModelId == null || embeddingModelId.isBlank()) {
            throw new IllegalArgumentException(
                    "Embedding model ID is required.");
        }

        if (dimensions < 1
                || queryEmbedding == null
                || queryEmbedding.length != dimensions) {
            throw new IllegalArgumentException(
                    "Query embedding dimensions are invalid.");
        }

        PGvector vector = new PGvector(queryEmbedding);
        String lexicalQuery = buildLexicalWebSearchQuery(query);
        boolean boostComponent = preferredComponent != null && !preferredComponent.isBlank();

        StringBuilder where = new StringBuilder(BASE_FROM_WHERE);
        where.append("""
                  AND e.embedding_model_id = ?
                  AND e.dimensions = ?
                """);

        List<Object> parameters = new ArrayList<>();
        parameters.add(organizationId);
        parameters.add(projectId);
        parameters.add(embeddingModelId);
        parameters.add(dimensions);

        appendFilters(where, parameters, component, tag);

        String componentBoostSql = boostComponent
                ? """
                        + CASE
                            WHEN LOWER(p.component) = LOWER(?) THEN 0.10
                            ELSE 0.0
                        END
                        """
                : "";

        String scoredSql = """
                SELECT
                    p.id,
                    p.revision,
                    p.problem,
                    p.symptoms,
                    p.component,
                    p.root_cause,
                    p.resolution_steps,
                    p.preconditions,
                    p.affected_versions,
                    p.verification,
                    p.limitations,
                    p.rollback,
                    p.tags,
                    e.indexed_at,
                    (e.embedding <=> ?::vector) AS vector_distance,
                    (
                        0.75 * (
                            1.0 - (e.embedding <=> ?::vector)
                        )
                        +
                        0.25 * (
                            ts_rank(
                                """ + TEXT_CONTENT + """
                    ,
                    websearch_to_tsquery('simple', ?)
                )
                /
                (
                    1.0 + ts_rank(
                        """ + TEXT_CONTENT + """
                                    ,
                                    websearch_to_tsquery('simple', ?)
                                )
                            )
                        )
                        """ + componentBoostSql + """
                    ) AS relevance
                """ + where;

        String countSql = "SELECT COUNT(*) FROM (" + scoredSql + ") scored WHERE scored.relevance >= ?";

        String contentSql = """
                SELECT
                    id,
                    revision,
                    problem,
                    symptoms,
                    component,
                    root_cause,
                    resolution_steps,
                    preconditions,
                    affected_versions,
                    verification,
                    limitations,
                    rollback,
                    tags,
                    indexed_at,
                    relevance
                FROM (
                """ + scoredSql + """
                ) scored
                WHERE scored.relevance >= ?
                ORDER BY
                    scored.relevance DESC,
                    scored.vector_distance ASC,
                    scored.indexed_at DESC,
                    scored.id ASC
                LIMIT ? OFFSET ?
                """;

        List<Object> baseParameters = new ArrayList<>();
        baseParameters.add(vector);
        baseParameters.add(vector);
        baseParameters.add(lexicalQuery);
        baseParameters.add(lexicalQuery);
        if (boostComponent) {
            baseParameters.add(preferredComponent.trim());
        }
        baseParameters.addAll(parameters);
        baseParameters.add(MIN_HYBRID_RELEVANCE);

        return executePage(
                countSql,
                new ArrayList<>(baseParameters),
                contentSql,
                new ArrayList<>(baseParameters),
                pageable,
                vector);
    }

    public Page<KnowledgeSearchResult> lexicalSearch(
            UUID organizationId,
            UUID projectId,
            String component,
            String tag,
            String query,
            Pageable pageable) {

        return lexicalSearchWithComponentBoost(
                organizationId,
                projectId,
                component,
                null,
                tag,
                query,
                pageable);
    }

    public Page<KnowledgeSearchResult> lexicalSearchWithComponentBoost(
            UUID organizationId,
            UUID projectId,
            String component,
            String preferredComponent,
            String tag,
            String query,
            Pageable pageable) {

        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException(
                    "Search query is required.");
        }

        String lexicalQuery = buildLexicalWebSearchQuery(query);
        boolean boostComponent = preferredComponent != null && !preferredComponent.isBlank();

        StringBuilder where = new StringBuilder(BASE_FROM_WHERE);
        where.append("  AND " + TEXT_CONTENT + """
                  @@ websearch_to_tsquery('simple', ?)
                """);

        List<Object> parameters = new ArrayList<>();
        parameters.add(organizationId);
        parameters.add(projectId);
        parameters.add(lexicalQuery);

        appendFilters(where, parameters, component, tag);

        String countSql = "SELECT COUNT(*) " + where;

        String componentBoostSql = boostComponent
                ? """
                        + CASE
                            WHEN LOWER(p.component) = LOWER(?) THEN 0.25
                            ELSE 0.0
                        END
                        """
                : "";

        String contentSql = """
                SELECT
                    p.id,
                    p.revision,
                    p.problem,
                    p.symptoms,
                    p.component,
                    p.root_cause,
                    p.resolution_steps,
                    p.preconditions,
                    p.affected_versions,
                    p.verification,
                    p.limitations,
                    p.rollback,
                    p.tags,
                    e.indexed_at,
                    (
                        ts_rank(
                            """ + TEXT_CONTENT + """
                            ,
                            websearch_to_tsquery('simple', ?)
                        )
                        """ + componentBoostSql + """
                    ) AS relevance
                """ + where + """
                ORDER BY
                    relevance DESC,
                    e.indexed_at DESC,
                    p.id ASC
                LIMIT ? OFFSET ?
                """;

        List<Object> contentParameters = new ArrayList<>();
        contentParameters.add(lexicalQuery);
        if (boostComponent) {
            contentParameters.add(preferredComponent.trim());
        }
        contentParameters.addAll(parameters);

        return executePage(
                countSql,
                new ArrayList<>(parameters),
                contentSql,
                contentParameters,
                pageable,
                null);
    }

    static String buildLexicalWebSearchQuery(String rawQuery) {
        String stripped = INVESTIGATION_LABEL_PREFIX
                .matcher(rawQuery)
                .replaceAll("");

        Set<String> terms = new LinkedHashSet<>();
        Matcher matcher = LEXICAL_TOKEN.matcher(stripped);

        while (matcher.find() && terms.size() < MAX_LEXICAL_TERMS) {
            String token = matcher.group().toLowerCase(Locale.ROOT);

            if (token.length() < 2 || LEXICAL_STOPWORDS.contains(token)) {
                continue;
            }

            terms.add(token);
        }

        if (terms.isEmpty()) {
            return rawQuery.trim();
        }

        return String.join(" or ", terms);
    }

    private void appendFilters(
            StringBuilder sql,
            List<Object> parameters,
            String component,
            String tag) {

        if (component != null && !component.isBlank()) {
            sql.append("""
                      AND LOWER(p.component) = LOWER(?)
                    """);
            parameters.add(component);
        }

        if (tag != null && !tag.isBlank()) {
            sql.append("""
                      AND ? = ANY(p.tags)
                    """);
            parameters.add(tag);
        }
    }

    private Page<KnowledgeSearchResult> executePage(
            String countSql,
            List<Object> countParameters,
            String contentSql,
            List<Object> contentParameters,
            Pageable pageable,
            PGvector queryVector) {

        return jdbcTemplate.execute(
                (ConnectionCallback<Page<KnowledgeSearchResult>>) connection -> {

                    if (queryVector != null) {
                        PGvector.registerTypes(connection);
                    }

                    long total = executeCount(
                            connection,
                            countSql,
                            countParameters);

                    List<KnowledgeSearchResult> content = executeContent(
                            connection,
                            contentSql,
                            contentParameters,
                            pageable);

                    return new PageImpl<>(
                            content,
                            pageable,
                            total);
                });
    }

    private long executeCount(
            Connection connection,
            String sql,
            List<Object> parameters) throws SQLException {

        try (PreparedStatement statement = connection.prepareStatement(sql)) {

            bindParameters(statement, parameters);

            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getLong(1);
            }
        }
    }

    private List<KnowledgeSearchResult> executeContent(
            Connection connection,
            String sql,
            List<Object> parameters,
            Pageable pageable) throws SQLException {

        List<KnowledgeSearchResult> results = new ArrayList<>();

        try (PreparedStatement statement = connection.prepareStatement(sql)) {

            bindParameters(statement, parameters);

            int nextParameter = parameters.size() + 1;

            statement.setInt(nextParameter, pageable.getPageSize());
            statement.setLong(nextParameter + 1, pageable.getOffset());

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    results.add(mapResult(resultSet));
                }
            }
        }

        return results;
    }

    private void bindParameters(
            PreparedStatement statement,
            List<Object> parameters) throws SQLException {

        for (int i = 0; i < parameters.size(); i++) {
            statement.setObject(i + 1, parameters.get(i));
        }
    }

    private KnowledgeSearchResult mapResult(
            ResultSet resultSet) throws SQLException {

        return new KnowledgeSearchResult(
                resultSet.getObject("id", UUID.class),
                resultSet.getInt("revision"),
                resultSet.getString("problem"),
                resultSet.getString("symptoms"),
                resultSet.getString("component"),
                resultSet.getString("root_cause"),
                resultSet.getString("resolution_steps"),
                resultSet.getString("preconditions"),
                readStringArray(resultSet.getArray("affected_versions")),
                resultSet.getString("verification"),
                resultSet.getString("limitations"),
                resultSet.getString("rollback"),
                readStringArray(resultSet.getArray("tags")),
                resultSet.getTimestamp("indexed_at").toInstant());
    }

    private List<String> readStringArray(Array sqlArray)
            throws SQLException {

        if (sqlArray == null) {
            return List.of();
        }

        Object value = sqlArray.getArray();

        if (value instanceof String[] strings) {
            return List.copyOf(Arrays.asList(strings));
        }

        Object[] values = (Object[]) value;

        List<String> result = new ArrayList<>(values.length);

        for (Object item : values) {
            result.add(item == null ? null : item.toString());
        }

        return result;
    }

    public Optional<KnowledgeSearchResult> findById(
            UUID organizationId,
            UUID projectId,
            UUID learningId) {

        String sql = """
                SELECT
                    p.id,
                    p.revision,
                    p.problem,
                    p.symptoms,
                    p.component,
                    p.root_cause,
                    p.resolution_steps,
                    p.preconditions,
                    p.affected_versions,
                    p.verification,
                    p.limitations,
                    p.rollback,
                    p.tags,
                    e.indexed_at
                """ + BASE_FROM_WHERE + """
                  AND p.id = ?
                """;

        return jdbcTemplate.query(
                sql,
                statement -> {
                    statement.setObject(1, organizationId);
                    statement.setObject(2, projectId);
                    statement.setObject(3, learningId);
                },
                resultSet -> {
                    if (!resultSet.next()) {
                        return Optional.empty();
                    }

                    return Optional.of(mapResult(resultSet));
                });
    }
}