package com.neversolvetwice.repository.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.neversolvetwice.repository.github.GitHubInstallationTokenClient.IssuedInstallationToken;

class RestClientGitHubInstallationTokenClientTest {

    private MockRestServiceServer mockServer;
    private RestClientGitHubInstallationTokenClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.github.com");
        mockServer = MockRestServiceServer.bindTo(builder).build();

        GitHubAppProperties properties = new GitHubAppProperties();
        properties.setEnabled(true);
        properties.setApiVersion("2022-11-28");

        client = new RestClientGitHubInstallationTokenClient(builder.build(), properties);
    }

    @Test
    void sendsExpectedHeadersAndParsesInstallationTokenResponse() {
        String fakeJwt = "header.payload.signature";
        String fakeToken = "ghs_parsed_token_value";

        mockServer.expect(requestTo("https://api.github.com/app/installations/42/access_tokens"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + fakeJwt))
                .andExpect(header("Accept", "application/vnd.github+json"))
                .andExpect(header("X-GitHub-Api-Version", "2022-11-28"))
                .andRespond(withSuccess(
                        """
                        {
                          "token": "%s",
                          "expires_at": "2027-01-02T11:00:00Z"
                        }
                        """.formatted(fakeToken),
                        MediaType.APPLICATION_JSON));

        IssuedInstallationToken issued = client.createInstallationToken(42L, fakeJwt);

        assertThat(issued.token()).isEqualTo(fakeToken);
        assertThat(issued.expiresAt()).isEqualTo(Instant.parse("2027-01-02T11:00:00Z"));
        assertThat(issued.toString()).doesNotContain(fakeToken);
        mockServer.verify();
    }

    @Test
    void sanitizesHttpErrorWithoutLeakingBodyOrJwt() {
        String fakeJwt = "sensitive.jwt.value";
        String rawErrorBody = "{\"message\":\"bad creds\",\"echo\":\"sensitive_secret_value\"}";

        mockServer.expect(requestTo("https://api.github.com/app/installations/42/access_tokens"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(rawErrorBody));

        assertThatThrownBy(() -> client.createInstallationToken(42L, fakeJwt))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> {
                    GitHubAuthenticationException authEx = (GitHubAuthenticationException) ex;
                    assertThat(authEx.getErrorCategory()).isEqualTo("GITHUB_TOKEN_HTTP_ERROR");
                    assertThat(authEx.getHttpStatus()).isEqualTo(401);
                    assertThat(authEx.getCause()).isNull();
                })
                .hasMessageNotContaining("sensitive_secret_value")
                .hasMessageNotContaining(fakeJwt);

        mockServer.verify();
    }

    @Test
    void rejectsResponseMissingTokenOrExpiry() {
        mockServer.expect(requestTo("https://api.github.com/app/installations/42/access_tokens"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"token\":\"\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.createInstallationToken(42L, "h.p.s"))
                .isInstanceOf(GitHubAuthenticationException.class)
                .satisfies(ex -> assertThat(((GitHubAuthenticationException) ex).getErrorCategory())
                        .isEqualTo("GITHUB_TOKEN_INVALID_RESPONSE"));

        mockServer.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 307})
    void postTokenRequestDoesNotFollowRedirectsWithRealSimpleClientHttpRequestFactory(int redirectStatus)
            throws IOException {
        AtomicInteger redirectTargetHits = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        String trapUrl = "http://127.0.0.1:" + port + "/redirect-target";

        server.createContext("/app/installations/42/access_tokens", exchange -> {
            exchange.getResponseHeaders().add("Location", trapUrl);
            exchange.sendResponseHeaders(redirectStatus, -1);
            exchange.close();
        });
        server.createContext("/redirect-target", exchange -> {
            redirectTargetHits.incrementAndGet();
            byte[] body = "{\"token\":\"should_never_be_read\",\"expires_at\":\"2027-01-02T11:00:00Z\"}"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
            requestFactory.setConnectTimeout(Duration.ofSeconds(5));
            requestFactory.setReadTimeout(Duration.ofSeconds(5));

            RestClient realClient = RestClient.builder()
                    .baseUrl("http://127.0.0.1:" + port)
                    .requestFactory(requestFactory)
                    .build();

            GitHubAppProperties properties = new GitHubAppProperties();
            properties.setEnabled(true);
            properties.setApiVersion("2022-11-28");

            RestClientGitHubInstallationTokenClient tokenClient =
                    new RestClientGitHubInstallationTokenClient(realClient, properties);

            assertThatThrownBy(() -> tokenClient.createInstallationToken(42L, "sensitive.jwt.value"))
                    .isInstanceOf(GitHubAuthenticationException.class)
                    .satisfies(ex -> {
                        GitHubAuthenticationException authEx = (GitHubAuthenticationException) ex;
                        assertThat(authEx.getErrorCategory()).isEqualTo("GITHUB_TOKEN_HTTP_ERROR");
                        assertThat(authEx.getHttpStatus()).isEqualTo(redirectStatus);
                        assertThat(authEx.getCause()).isNull();
                    })
                    .hasMessageNotContaining("sensitive.jwt.value")
                    .hasMessageNotContaining("redirect-target");

            assertThat(redirectTargetHits.get()).isZero();
        } finally {
            server.stop(0);
        }
    }
}
