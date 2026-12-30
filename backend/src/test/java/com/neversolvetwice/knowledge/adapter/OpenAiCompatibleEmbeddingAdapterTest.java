package com.neversolvetwice.knowledge.adapter;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

import com.neversolvetwice.issue.ai.config.EmbeddingProperties;
import com.neversolvetwice.knowledge.model.EmbeddingResult;

class OpenAiCompatibleEmbeddingAdapterTest {

        private static final String API_KEY = "test-embedding-api-key";
        private static final String MODEL = "test-embedding-model";
        private static final String BASE_URL = "https://embedding.example.com/v1";

        private EmbeddingProperties properties;
        private MockRestServiceServer server;
        private OpenAiCompatibleEmbeddingAdapter adapter;

        @BeforeEach
        void setUp() {

                properties = new EmbeddingProperties();
                properties.setEnabled(true);
                properties.setProvider("test-provider");
                properties.setBaseUrl(BASE_URL);
                properties.setApiKey(API_KEY);
                properties.setModel(MODEL);
                properties.setDimensions(3);

                RestClient.Builder builder = RestClient.builder()
                                .baseUrl(BASE_URL);

                server = MockRestServiceServer
                                .bindTo(builder)
                                .build();

                adapter = new OpenAiCompatibleEmbeddingAdapter(
                                builder.build(),
                                properties);
        }

        @Test
        void shouldParseSuccessfulEmbeddingResponse() {

                String response = """
                                {
                                  "data": [
                                    {
                                      "embedding": [0.1, 0.2, 0.3],
                                      "index": 0
                                    }
                                  ]
                                }
                                """;

                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andExpect(method(org.springframework.http.HttpMethod.POST))
                                .andExpect(header(
                                                "Authorization",
                                                "Bearer " + API_KEY))
                                .andExpect(headerDoesNotExist("api-subscription-key"))
                                .andExpect(content().contentTypeCompatibleWith(
                                                MediaType.APPLICATION_JSON))
                                .andExpect(jsonPath("$.model").value(MODEL))
                                .andExpect(jsonPath("$.input").value("Premium calculation failure"))
                                .andRespond(withSuccess(
                                                response,
                                                MediaType.APPLICATION_JSON));

                EmbeddingResult result = adapter.embed(
                                "Premium calculation failure");

                assertEquals(3, result.dimensions());
                assertEquals(
                                java.util.List.of(0.1, 0.2, 0.3),
                                result.values());

                server.verify();
        }

        @Test
        void shouldReturnConfiguredProviderAndModel() {

                assertEquals("test-provider", adapter.providerName());
                assertEquals(MODEL, adapter.modelName());
        }

        @Test
        void shouldRejectBlankInput() {

                assertThrows(
                                IllegalArgumentException.class,
                                () -> adapter.embed("  "));
        }

        @Test
        void shouldRejectIncompleteConfiguration() {

                properties.setApiKey("");

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.embed("Some text"));
        }

        @Test
        void shouldRejectEmptyProviderResponse() {

                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andRespond(withSuccess(
                                                """
                                                                {
                                                                  "data": []
                                                                }
                                                                """,
                                                MediaType.APPLICATION_JSON));

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.embed("Some text"));

                server.verify();
        }

        @Test
        void shouldRejectResponseWithoutIndexZero() {

                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andRespond(withSuccess(
                                                """
                                                                {
                                                                  "data": [
                                                                    {
                                                                      "embedding": [0.1, 0.2, 0.3],
                                                                      "index": 1
                                                                    }
                                                                  ]
                                                                }
                                                                """,
                                                MediaType.APPLICATION_JSON));

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.embed("Some text"));

                server.verify();
        }

        @Test
        void shouldRejectEmptyVector() {

                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andRespond(withSuccess(
                                                """
                                                                {
                                                                  "data": [
                                                                    {
                                                                      "embedding": [],
                                                                      "index": 0
                                                                    }
                                                                  ]
                                                                }
                                                                """,
                                                MediaType.APPLICATION_JSON));

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.embed("Some text"));

                server.verify();
        }

        @Test
        void shouldRejectIncorrectVectorDimensions() {

                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andRespond(withSuccess(
                                                """
                                                                {
                                                                  "data": [
                                                                    {
                                                                      "embedding": [0.1, 0.2],
                                                                      "index": 0
                                                                    }
                                                                  ]
                                                                }
                                                                """,
                                                MediaType.APPLICATION_JSON));

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.embed("Some text"));

                server.verify();
        }

        @Test
        void shouldPropagateUnauthorizedProviderResponse() {

                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andRespond(withUnauthorizedRequest());

                assertThrows(
                                HttpClientErrorException.class,
                                () -> adapter.embed("Some text"));

                server.verify();
        }

        @Test
        void shouldPropagateRateLimitResponse() {

                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andRespond(withTooManyRequests());

                assertThrows(
                                HttpClientErrorException.class,
                                () -> adapter.embed("Some text"));

                server.verify();
        }

        @Test
        void shouldPropagateProviderServerError() {

                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andRespond(withServerError());

                assertThrows(
                                HttpServerErrorException.class,
                                () -> adapter.embed("Some text"));

                server.verify();
        }

        @Test
        void shouldSendSubscriptionKeyHeaderForSarvamProvider() {

                properties.setProvider("sarvam");

                String response = """
                                {
                                  "data": [
                                    {
                                      "embedding": [0.1, 0.2, 0.3],
                                      "index": 0
                                    }
                                  ]
                                }
                                """;

                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andExpect(method(org.springframework.http.HttpMethod.POST))
                                .andExpect(header("api-subscription-key", API_KEY))
                                .andExpect(headerDoesNotExist("Authorization"))
                                .andRespond(withSuccess(
                                                response,
                                                MediaType.APPLICATION_JSON));

                EmbeddingResult result = adapter.embed("Premium calculation failure");

                assertEquals(3, result.dimensions());

                server.verify();
        }

        @Test
        void shouldApplyEmbeddingGemmaPrefixesOnlyForEmbeddingGemmaModels() {
                String response = """
                                {
                                  "data": [
                                    {
                                      "embedding": [0.1, 0.2, 0.3],
                                      "index": 0
                                    }
                                  ]
                                }
                                """;

                properties.setModel("embeddinggemma-2");
                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andExpect(jsonPath("$.input").value("task: search result | query: timeout"))
                                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

                adapter.embedQuery("timeout");
                server.verify();

                server.reset();
                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andExpect(jsonPath("$.input").value("title: none | text: Pool exhausted"))
                                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

                adapter.embedDocument("Pool exhausted");
                server.verify();

                properties.setModel("text-embedding-3-small");
                server.reset();
                server.expect(requestTo(BASE_URL + "/embeddings"))
                                .andExpect(jsonPath("$.input").value("timeout"))
                                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

                adapter.embedQuery("timeout");
                server.verify();
        }
}
