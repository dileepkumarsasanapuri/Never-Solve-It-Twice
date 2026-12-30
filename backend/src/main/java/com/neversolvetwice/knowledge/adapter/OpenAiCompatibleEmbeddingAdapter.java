package com.neversolvetwice.knowledge.adapter;

import java.util.List;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.neversolvetwice.issue.ai.config.EmbeddingProperties;
import com.neversolvetwice.knowledge.model.EmbeddingResult;
import com.neversolvetwice.knowledge.port.EmbeddingPort;

@Component
@ConditionalOnProperty(prefix = "ai.embedding", name = "enabled", havingValue = "true")
public class OpenAiCompatibleEmbeddingAdapter implements EmbeddingPort {

        private final RestClient restClient;
        private final EmbeddingProperties properties;

        public OpenAiCompatibleEmbeddingAdapter(
                        @Qualifier("embeddingRestClient") RestClient embeddingRestClient,
                        EmbeddingProperties properties) {

                this.restClient = embeddingRestClient;
                this.properties = properties;
        }

        @Override
        public EmbeddingResult embed(String text) {

                if (text == null || text.isBlank()) {
                        throw new IllegalArgumentException(
                                        "Text to embed must not be blank.");
                }

                if (!properties.isConfigurationComplete()) {
                        throw new IllegalStateException(
                                        "Embedding provider configuration is incomplete.");
                }

                EmbeddingRequest request = new EmbeddingRequest(
                                properties.getModel(),
                                text);

                EmbeddingResponse response = restClient
                                .post()
                                .uri("/embeddings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .accept(MediaType.APPLICATION_JSON)
                                .headers(this::applyAuthentication)
                                .body(request)
                                .retrieve()
                                .body(EmbeddingResponse.class);

                if (response == null
                                || response.data() == null
                                || response.data().isEmpty()) {
                        throw new IllegalStateException(
                                        "Embedding provider returned an empty response.");
                }

                EmbeddingData firstResult = response.data().stream()
                                .filter(item -> item != null && item.index() == 0)
                                .findFirst()
                                .orElseThrow(() -> new IllegalStateException(
                                                "Embedding provider returned no result at index zero."));

                if (firstResult.embedding() == null
                                || firstResult.embedding().isEmpty()) {
                        throw new IllegalStateException(
                                        "Embedding provider returned an empty vector.");
                }

                EmbeddingResult result = new EmbeddingResult(
                                firstResult.embedding());

                if (result.dimensions() != properties.getDimensions()) {
                        throw new IllegalStateException(
                                        "Embedding provider returned "
                                                        + result.dimensions()
                                                        + " dimensions, but "
                                                        + properties.getDimensions()
                                                        + " were configured.");
                }

                return result;
        }

        @Override
        public EmbeddingResult embedQuery(String query) {
                if (query == null || query.isBlank()) {
                        throw new IllegalArgumentException(
                                        "Query to embed must not be blank.");
                }

                String formatted = isEmbeddingGemma()
                                ? "task: search result | query: " + query.trim()
                                : query.trim();

                return embed(formatted);
        }

        @Override
        public EmbeddingResult embedDocument(String document) {
                if (document == null || document.isBlank()) {
                        throw new IllegalArgumentException(
                                        "Document to embed must not be blank.");
                }

                String formatted = isEmbeddingGemma()
                                ? "title: none | text: " + document
                                : document;

                return embed(formatted);
        }

        private boolean isEmbeddingGemma() {
                String model = properties.getModel();
                return model != null
                                && model.trim().toLowerCase(java.util.Locale.ROOT)
                                                .contains("embeddinggemma");
        }

        @Override
        public String providerName() {
                return properties.getProvider();
        }

        @Override
        public String modelName() {
                return properties.getModel();
        }

        private void applyAuthentication(HttpHeaders headers) {
                if ("sarvam".equalsIgnoreCase(properties.getProvider().trim())) {
                        headers.set("api-subscription-key", properties.getApiKey());
                        return;
                }

                headers.setBearerAuth(properties.getApiKey());
        }

        private record EmbeddingRequest(
                        String model,
                        String input) {
        }

        private record EmbeddingResponse(
                        List<EmbeddingData> data) {
        }

        private record EmbeddingData(
                        List<Double> embedding,
                        int index) {
        }
}
