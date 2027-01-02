package com.neversolvetwice.repository.github;

import java.time.Instant;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
@ConditionalOnProperty(prefix = "github.app", name = "enabled", havingValue = "true")
public class RestClientGitHubInstallationTokenClient implements GitHubInstallationTokenClient {

    private static final String GITHUB_JSON_MEDIA_TYPE = "application/vnd.github+json";

    private final RestClient restClient;
    private final String apiVersion;

    public RestClientGitHubInstallationTokenClient(
            @Qualifier("githubAuthRestClient") RestClient githubAuthRestClient,
            GitHubAppProperties properties) {

        this.restClient = Objects.requireNonNull(githubAuthRestClient, "githubAuthRestClient is required.");
        Objects.requireNonNull(properties, "GitHubAppProperties is required.");
        if (properties.getApiVersion() == null || properties.getApiVersion().isBlank()) {
            throw new IllegalArgumentException("GitHub API version is required.");
        }
        this.apiVersion = properties.getApiVersion().trim();
    }

    @Override
    public IssuedInstallationToken createInstallationToken(long installationId, String appJwt) {
        if (installationId <= 0L) {
            throw new IllegalArgumentException("GitHub installation ID must be positive.");
        }
        if (appJwt == null || appJwt.isBlank()) {
            throw new IllegalArgumentException("GitHub App JWT must not be blank.");
        }

        InstallationTokenResponse response;
        try {
            response = restClient
                    .post()
                    .uri("/app/installations/{installationId}/access_tokens", installationId)
                    .header("Accept", GITHUB_JSON_MEDIA_TYPE)
                    .header("X-GitHub-Api-Version", apiVersion)
                    .headers(headers -> headers.setBearerAuth(appJwt))
                    .contentType(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(HttpStatusCode::is3xxRedirection, (request, httpResponse) -> {
                        int status = httpResponse.getStatusCode().value();
                        throw new GitHubAuthenticationException(
                                "GITHUB_TOKEN_HTTP_ERROR",
                                status,
                                "GitHub installation token request received unexpected redirect status " + status + ".");
                    })
                    .body(InstallationTokenResponse.class);
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            throw new GitHubAuthenticationException(
                    "GITHUB_TOKEN_HTTP_ERROR",
                    status,
                    "GitHub installation token request failed with HTTP status " + status + ".");
        } catch (ResourceAccessException exception) {
            throw new GitHubAuthenticationException(
                    "GITHUB_TOKEN_NETWORK_ERROR",
                    "GitHub installation token request could not reach GitHub API.");
        } catch (RestClientException exception) {
            throw new GitHubAuthenticationException(
                    "GITHUB_TOKEN_CLIENT_ERROR",
                    "GitHub installation token request failed unexpectedly.");
        }

        if (response == null
                || response.token() == null
                || response.token().isBlank()
                || response.expires_at() == null) {
            throw new GitHubAuthenticationException(
                    "GITHUB_TOKEN_INVALID_RESPONSE",
                    "GitHub installation token response was missing required fields.");
        }

        return new IssuedInstallationToken(response.token(), response.expires_at());
    }

    private record InstallationTokenResponse(String token, Instant expires_at) {

        @Override
        public String toString() {
            return "InstallationTokenResponse{token=[REDACTED], expires_at=" + expires_at + '}';
        }
    }
}
