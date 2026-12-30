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

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class SarvamChatModelAdapterTest {

        private MockRestServiceServer mockServer;
        private SarvamChatModelAdapter adapter;
        private ChatModelProperties properties;

        @BeforeEach
        void setUp() {

                RestClient.Builder builder = RestClient.builder()
                                .baseUrl("https://api.sarvam.ai/v2");

                mockServer = MockRestServiceServer.bindTo(builder).build();

                properties = new ChatModelProperties();
                properties.setEnabled(true);
                properties.setProvider("sarvam");
                properties.setBaseUrl("https://api.sarvam.ai/v2");
                properties.setApiKey("test-sarvam-key");
                properties.setModel("sarvam-105b");
                properties.setTemperature(0.2);
                properties.setMaxCompletionTokens(4096);

                adapter = new SarvamChatModelAdapter(
                                builder.build(),
                                properties,
                                new ObjectMapper());
        }

        @Test
        void shouldSendSarvamRequestAndParseSuccessfulResponse() {

                mockServer.expect(requestTo(
                                "https://api.sarvam.ai/v2/chat/completions"))
                                .andExpect(method(HttpMethod.POST))
                                .andExpect(header(
                                                "api-subscription-key",
                                                "test-sarvam-key"))
                                .andExpect(content().contentTypeCompatibleWith(
                                                MediaType.APPLICATION_JSON))
                                .andExpect(jsonPath("$.model").value("sarvam-105b"))
                                .andExpect(jsonPath("$.temperature").value(0.2))
                                .andExpect(jsonPath("$.max_tokens").value(4096))
                                .andExpect(jsonPath("$.reasoning_effort").value(
                                                org.hamcrest.Matchers.nullValue()))
                                .andExpect(jsonPath("$.messages.length()").value(2))
                                .andExpect(jsonPath("$.messages[0].role").value("system"))
                                .andExpect(jsonPath("$.messages[1].role").value("user"))
                                .andExpect(jsonPath("$.response_format.type")
                                                .value("json_schema"))
                                .andExpect(jsonPath("$.response_format.json_schema.name")
                                                .value("issue_analysis_result"))
                                .andExpect(jsonPath("$.response_format.json_schema.strict")
                                                .value(true))
                                .andExpect(jsonPath(
                                                "$.response_format.json_schema.schema.additionalProperties")
                                                .value(false))
                                .andExpect(jsonPath(
                                                "$.response_format.json_schema.schema.properties.summary.minLength")
                                                .value(1))
                                .andExpect(jsonPath(
                                                "$.response_format.json_schema.schema.properties.probableRootCause.minLength")
                                                .value(1))
                                .andExpect(jsonPath(
                                                "$.response_format.json_schema.schema.properties.investigationSteps.minItems")
                                                .value(1))
                                .andExpect(jsonPath(
                                                "$.response_format.json_schema.schema.properties.investigationSteps.items.minLength")
                                                .value(1))
                                .andExpect(jsonPath(
                                                "$.response_format.json_schema.schema.required.length()")
                                                .value(6))
                                .andRespond(withSuccess(
                                                """
                                                                {
                                                                  "choices": [
                                                                    {
                                                                      "message": {
                                                                        "role": "assistant",
                                                                        "content": "{\\"summary\\":\\"Premium calculation regression\\",\\"probableRootCause\\":\\"Incorrect renewal calculation\\",\\"contributingFactors\\":[\\"Changed calculation logic\\"],\\"investigationSteps\\":[\\"Inspect the renewal calculation inputs\\",\\"Check whether the previous premium is added to the recalculated premium\\"],\\"suggestedFixes\\":[\\"Correct the calculation formula\\"],\\"confidence\\":0.85}"
                                                                      },
                                                                      "finish_reason": "stop"
                                                                    }
                                                                  ]
                                                                }
                                                                """,
                                                MediaType.APPLICATION_JSON));

                IssueAnalysisResult result = adapter.analyze(
                                new IssueAnalysisInput(
                                                "Premium calculation regression",
                                                "Renewal premium is calculated incorrectly.",
                                                "Premium",
                                                "PREMIUM_CALCULATION_ERROR",
                                                "Production",
                                                "2.1"));

                assertEquals(
                                "Premium calculation regression",
                                result.summary());

                assertEquals(
                                "Incorrect renewal calculation",
                                result.probableRootCause());

                assertEquals(
                                1,
                                result.contributingFactors().size());

                assertEquals(
                                2,
                                result.investigationSteps().size());

                assertEquals(
                                "Inspect the renewal calculation inputs",
                                result.investigationSteps().getFirst());

                assertEquals(
                                "Correct the calculation formula",
                                result.suggestedFixes().getFirst());

                assertEquals(0.85, result.confidence());

                assertEquals("sarvam", adapter.providerName());
                assertEquals("sarvam-105b", adapter.modelName());

                mockServer.verify();
        }

        @Test
        void shouldIncludeHistoricalKnowledgeEvidenceInUserPrompt() {

                InvestigationEvidence evidence = sampleEvidence();

                mockServer.expect(requestTo(
                                "https://api.sarvam.ai/v2/chat/completions"))
                                .andExpect(jsonPath("$.messages.length()").value(2))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(org.hamcrest.Matchers.containsString(
                                                                evidence.learningId().toString())))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(org.hamcrest.Matchers.containsString("REVISION:\n2")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(org.hamcrest.Matchers.containsString("SUPPORTING")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(org.hamcrest.Matchers.containsString(
                                                                "Both component and version match.")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(org.hamcrest.Matchers.containsString(
                                                                "Previous premium was added twice.")))
                                .andExpect(jsonPath("$.messages[1].content")
                                                .value(org.hamcrest.Matchers.containsString(
                                                                "Verified by regression tests.")))
                                .andRespond(withSuccess(
                                                """
                                                                {
                                                                  "choices": [
                                                                    {
                                                                      "message": {
                                                                        "role": "assistant",
                                                                        "content": "{\\"summary\\":\\"Premium regression\\",\\"probableRootCause\\":\\"Incorrect renewal calculation\\",\\"contributingFactors\\":[\\"Duplicate premium addition\\"],\\"investigationSteps\\":[\\"Inspect renewal logic\\"],\\"suggestedFixes\\":[\\"Correct calculation\\"],\\"confidence\\":0.9}"
                                                                      },
                                                                      "finish_reason": "stop"
                                                                    }
                                                                  ]
                                                                }
                                                                """,
                                                MediaType.APPLICATION_JSON));

                IssueAnalysisResult result = adapter.analyze(
                                sampleInput(),
                                List.of(evidence));

                assertEquals("Premium regression", result.summary());

                mockServer.verify();
        }

        @Test
        void shouldRejectNullInput() {

                assertThrows(
                                NullPointerException.class,
                                () -> adapter.analyze(null));
        }

        @Test
        void shouldRejectMissingApiKey() {

                properties.setApiKey("");

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.analyze(
                                                new IssueAnalysisInput(
                                                                "Test issue",
                                                                "Test description",
                                                                null,
                                                                null,
                                                                null,
                                                                null)));

                mockServer.verify();
        }

        @Test
        void shouldRejectEmptyProviderResponse() {

                mockServer.expect(requestTo(
                                "https://api.sarvam.ai/v2/chat/completions"))
                                .andRespond(withSuccess("""
                                                {"choices":[]}
                                                """, MediaType.APPLICATION_JSON));

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.analyze(sampleInput()));

                mockServer.verify();
        }

        @Test
        void shouldRejectInvalidJsonFromProvider() {

                mockServer.expect(requestTo(
                                "https://api.sarvam.ai/v2/chat/completions"))
                                .andRespond(withSuccess("""
                                                {
                                                  "choices": [
                                                    {
                                                      "message": {
                                                        "content": "not valid json"
                                                      },
                                                      "finish_reason": "stop"
                                                    }
                                                  ]
                                                }
                                                """, MediaType.APPLICATION_JSON));

                assertThrows(
                                IllegalStateException.class,
                                () -> adapter.analyze(sampleInput()));

                mockServer.verify();
        }

        @Test
        void shouldRejectTruncatedProviderResponse() {

                mockServer.expect(requestTo(
                                "https://api.sarvam.ai/v2/chat/completions"))
                                .andRespond(withSuccess("""
                                                {
                                                  "choices": [
                                                    {
                                                      "message": {
                                                        "content": "{\\"summary\\":"
                                                      },
                                                      "finish_reason": "length"
                                                    }
                                                  ]
                                                }
                                                """, MediaType.APPLICATION_JSON));

                IllegalStateException exception = assertThrows(
                                IllegalStateException.class,
                                () -> adapter.analyze(sampleInput()));

                assertTrue(exception.getMessage().contains("truncated"));

                mockServer.verify();
        }

        @Test
        void shouldPropagateUnauthorizedProviderResponse() {

                mockServer.expect(requestTo(
                                "https://api.sarvam.ai/v2/chat/completions"))
                                .andRespond(withStatus(HttpStatus.FORBIDDEN));

                assertThrows(
                                HttpClientErrorException.Forbidden.class,
                                () -> adapter.analyze(sampleInput()));

                mockServer.verify();
        }

        @Test
        void shouldPropagateRateLimitResponse() {

                mockServer.expect(requestTo(
                                "https://api.sarvam.ai/v2/chat/completions"))
                                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

                assertThrows(
                                HttpClientErrorException.TooManyRequests.class,
                                () -> adapter.analyze(sampleInput()));

                mockServer.verify();
        }

        @Test
        void shouldPropagateInternalServerErrorFromProvider() {

                mockServer.expect(requestTo(
                                "https://api.sarvam.ai/v2/chat/completions"))
                                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

                assertThrows(
                                HttpServerErrorException.InternalServerError.class,
                                () -> adapter.analyze(sampleInput()));

                mockServer.verify();
        }

        private IssueAnalysisInput sampleInput() {

                return new IssueAnalysisInput(
                                "Premium calculation regression",
                                "Renewal premium is calculated incorrectly.",
                                "Premium",
                                "PREMIUM_CALCULATION_ERROR",
                                "Production",
                                "2.1");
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
        void shouldRejectPlaceholderAnalysisReturnedByProvider() {

                mockServer.expect(requestTo(
                                "https://api.sarvam.ai/v2/chat/completions"))
                                .andRespond(withSuccess(
                                                """
                                                                {
                                                                  "choices": [
                                                                    {
                                                                      "message": {
                                                                        "role": "assistant",
                                                                        "content": "{\\"summary\\":\\"...\\",\\"probableRootCause\\":\\"...\\",\\"contributingFactors\\":[],\\"investigationSteps\\":[],\\"suggestedFixes\\":[],\\"confidence\\":0.0}"
                                                                      },
                                                                      "finish_reason": "stop"
                                                                    }
                                                                  ]
                                                                }
                                                                """,
                                                MediaType.APPLICATION_JSON));

                IllegalStateException exception = assertThrows(
                                IllegalStateException.class,
                                () -> adapter.analyze(sampleInput()));

                assertEquals(
                                "Sarvam returned an invalid analysis response.",
                                exception.getMessage());

                mockServer.verify();
        }
}
