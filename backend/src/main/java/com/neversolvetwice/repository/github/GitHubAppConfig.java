package com.neversolvetwice.repository.github;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(GitHubAppProperties.class)
public class GitHubAppConfig {

    @Bean(name = "githubAuthRestClient")
    @ConditionalOnProperty(prefix = "github.app", name = "enabled", havingValue = "true")
    public RestClient githubAuthRestClient(
            RestClient.Builder builder,
            GitHubAppProperties properties) {

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getConnectTimeout());
        requestFactory.setReadTimeout(properties.getReadTimeout());

        return builder
                .baseUrl(properties.normalizedApiBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
