
package com.neversolvetwice.issue.ai.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neversolvetwice.issue.ai.config.ChatModelProperties;
import com.neversolvetwice.issue.ai.model.InvestigationEvidence;
import com.neversolvetwice.issue.ai.model.IssueAnalysisInput;
import com.neversolvetwice.issue.ai.model.IssueAnalysisResult;
import com.neversolvetwice.issue.ai.model.KnowledgeApplicability;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.hamcrest.Matchers.containsString;

class OpenAiCompatibleChatModelAdapterTest {

        private static final String API_KEY = "test-groq-api-key";

        private static final String MODEL = "openai/gpt-oss-120b";

        private ChatModelProperties properties;

        private MockRestServiceServer server;

        private OpenAiCompatibleChatModelAdapter adapter;

        private ObjectMapper objectMapper;

        @BeforeEach
        void setUp() {

                properties = new ChatModelProperties();

                properties.setEnabled(true);
                properties.setProvider("groq");
                properties.setBaseUrl(
                                "https://api.groq.com/openai/v1");
                properties.setApiKey(API_KEY);
                properties.setModel(MODEL);

                objectMapper = new ObjectMapper();

                RestClient.Builder builder = RestClient.builder().baseUrl(properties.getBaseUrl());

                server = MockRestServiceServer
                                .bindTo(builder)
                                .build();

                adapter = new OpenAiCompatibleChatModelAdapter(
                                builder.build(),
                                properties,
                                objectMapper);
        }

        @Test
        void shouldParseSuccessfulAnalysisResponse() {

                String response = """
                                {
                                  "choices": [
                                    {
                                      "message": {
                                        "role": "assistant",
                                        "content": "{\\"summary\\":\\"Premium calculation failure\\",\\"probableRootCause\\":\\"Incorrect renewal calculation\\",\\"contributingFactors\\":[\\"Incorrect formula\\"],\\"investigationSteps\\":[\\"Inspect calculation logic\\"],\\"suggestedFixes\\":[\\"Correct the formula\\"],\\"confidence\\":0.92}"
                                      }
                                    }
                                  ]
                                }
                                """;

                server.expect(requestTo(
                                "https://api.groq.com/openai/v1/chat/completions"))
                                .andExpect(method(org.springframework.http.HttpMethod.POST))
                                .andExpect(header(
                                                "Authorization",
                                                "Bearer " + API_KEY))
                                .andExpect(content().contentTypeCompatibleWith(
                                                MediaType.APPLICATION_JSON))
                                .andExpect(jsonPath("$.model").value(MODEL))
                                .andExpect(jsonPath("$.temperature").value(0.2))
                                .andExpect(jsonPath("$.max_completion_tokens").value(4096))
                                .andExpect(jsonPath("$.response_format.type").value("json_object"))
                                .andExpect(jsonPath("$.messages[0].role").value("system"))
                                .andExpect(jsonPath("$.messages[1].role").value("user"))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString("Premium calculation failure")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString("PREMIUM_CALCULATION_ERROR")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString("Production")))
                                .andRespond(withSuccess(
                                                response,
                                                MediaType.APPLICATION_JSON));

                IssueAnalysisResult result = adapter.analyze(validInput());

                assertEquals(
                                "Premium calculation failure",
                                result.summary());

                assertEquals(
                                "Incorrect renewal calculation",
                                result.probableRootCause());

                assertEquals(0.92, result.confidence());

                assertEquals(1, result.contributingFactors().size());

                server.verify();
        }

        @Test
        void shouldIncludeHistoricalKnowledgeEvidenceInUserPrompt() {

                InvestigationEvidence evidence = sampleEvidence();

                String response = """
                                {
                                  "choices": [
                                    {
                                      "message": {
                                        "role": "assistant",
                                        "content": "{\\"summary\\":\\"Premium regression\\",\\"probableRootCause\\":\\"Incorrect renewal calculation\\",\\"contributingFactors\\":[\\"Duplicate premium addition\\"],\\"investigationSteps\\":[\\"Inspect renewal logic\\"],\\"suggestedFixes\\":[\\"Correct calculation\\"],\\"confidence\\":0.9}"
                                      }
                                    }
                                  ]
                                }
                                """;

                server.expect(requestTo(
                                "https://api.groq.com/openai/v1/chat/completions"))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString(
                                                                evidence.learningId().toString())))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString("REVISION:\n2")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString("SUPPORTING")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString(
                                                                "Both component and version match.")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString(
                                                                "Previous premium was added twice.")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString(
                                                                "Verified by regression tests.")))
                                .andRespond(withSuccess(
                                                response,
                                                MediaType.APPLICATION_JSON));

                IssueAnalysisResult result = adapter.analyze(
                                validInput(),
                                List.of(evidence));

                assertEquals("Premium regression", result.summary());

                server.verify();
        }

        @Test
        void shouldReturnConfiguredProviderAndModel() {

                assertEquals("groq", adapter.providerName());

                assertEquals(MODEL, adapter.modelName());
        }

        @Test
        void shouldRejectInvalidJsonResponse() {

                String response = """
                                {
                                  "choices": [
                                    {
                                      "message": {
                                        "role": "assistant",
                                        "content": "This is not valid JSON"
                                      }
                                    }
                                  ]
                                }
                                """;

                server.expect(requestTo(
                                "https://api.groq.com/openai/v1/chat/completions"))
                                .andRespond(withSuccess(
                                                response,
                                                MediaType.APPLICATION_JSON));

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.analyze(validInput()));

                server.verify();
        }

        @Test
        void shouldRejectEmptyProviderResponse() {

                String response = """
                                {
                                  "choices": []
                                }
                                """;

                server.expect(requestTo(
                                "https://api.groq.com/openai/v1/chat/completions"))
                                .andRespond(withSuccess(
                                                response,
                                                MediaType.APPLICATION_JSON));

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.analyze(validInput()));

                server.verify();
        }

        @Test
        void shouldPropagateUnauthorizedProviderResponse() {

                server.expect(requestTo(
                                "https://api.groq.com/openai/v1/chat/completions"))
                                .andRespond(withUnauthorizedRequest());

                assertThrows(
                                org.springframework.web.client.HttpClientErrorException.class,
                                () -> adapter.analyze(validInput()));

                server.verify();
        }

        @Test
        void shouldPropagateRateLimitResponse() {

                server.expect(requestTo(
                                "https://api.groq.com/openai/v1/chat/completions"))
                                .andRespond(withTooManyRequests());

                assertThrows(
                                org.springframework.web.client.HttpClientErrorException.class,
                                () -> adapter.analyze(validInput()));

                server.verify();
        }

        @Test
        void shouldPropagateServerErrorResponse() {

                server.expect(requestTo(
                                "https://api.groq.com/openai/v1/chat/completions"))
                                .andRespond(withServerError());

                assertThrows(
                                org.springframework.web.client.HttpServerErrorException.class,
                                () -> adapter.analyze(validInput()));

                server.verify();
        }

        @Test
        void shouldRejectMissingApiKey() {

                properties.setApiKey("");

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.analyze(validInput()));
        }

        private IssueAnalysisInput validInput() {

                return new IssueAnalysisInput(
                                "Premium calculation failure",
                                "Premium is incorrectly calculated during renewal.",
                                "PolicyEngine",
                                "PREMIUM_CALCULATION_ERROR",
                                "Production",
                                "2.4.1");
        }

        private InvestigationEvidence sampleEvidence() {

                return new InvestigationEvidence(
                                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                                2,
                                KnowledgeApplicability.SUPPORTING,
                                "Both component and version match.",
                                "Premium renewal calculation",
                                "Renewal premium increases unexpectedly.",
                                "PolicyEngine",
                                "Previous premium was added twice.",
                                "Recalculate renewal premium independently.",
                                "Policy must be active.",
                                List.of("2.1"),
                                "Verified by regression tests.",
                                "Applies only to renewal calculations.",
                                "Revert the renewal calculation change.",
                                List.of("premium", "renewal"));
        }

        @Test
        void shouldHandleMissingOptionalIssueFields() {

                String response = """
                                {
                                  "choices": [
                                    {
                                      "message": {
                                        "role": "assistant",
                                        "content": "{\\"summary\\":\\"Issue detected\\",\\"probableRootCause\\":\\"Unknown cause\\",\\"contributingFactors\\":[],\\"investigationSteps\\":[\\"Inspect logs\\"],\\"suggestedFixes\\":[],\\"confidence\\":0.5}"
                                      }
                                    }
                                  ]
                                }
                                """;

                server.expect(requestTo(
                                "https://api.groq.com/openai/v1/chat/completions"))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(containsString("Not provided")))
                                .andRespond(withSuccess(
                                                response,
                                                MediaType.APPLICATION_JSON));

                IssueAnalysisInput input = new IssueAnalysisInput(
                                "Issue detected",
                                "Unexpected application behavior",
                                null,
                                null,
                                null,
                                null);

                IssueAnalysisResult result = adapter.analyze(input);

                assertEquals("Issue detected", result.summary());

                server.verify();
        }

        @Test
        void shouldRejectTruncatedResponse() {
                String response = """
                                {
                                  "choices": [
                                    {
                                      "finish_reason": "length",
                                      "message": {
                                        "role": "assistant",
                                        "content": "{\\"summary\\":\\"Truncated\\"}"
                                      }
                                    }
                                  ]
                                }
                                """;

                server.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

                IllegalStateException exception = assertThrows(
                                IllegalStateException.class,
                                () -> adapter.analyze(validInput()));

                assertTrue(exception.getMessage().contains("truncated"));
                server.verify();
        }
}
