package com.neversolvetwice.issue.ai.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({
                ChatModelProperties.class,
                EmbeddingProperties.class
})
public class AiClientConfig {

        @Bean
        public RestClient aiRestClient(
                        RestClient.Builder builder,
                        ChatModelProperties properties) {

                SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();

                requestFactory.setConnectTimeout(
                                properties.getConnectTimeout());

                requestFactory.setReadTimeout(
                                properties.getReadTimeout());

                return builder
                                .baseUrl(properties.getBaseUrl())
                                .requestFactory(requestFactory)
                                .build();
        }

        @Bean
        public RestClient embeddingRestClient(
                        RestClient.Builder builder,
                        EmbeddingProperties properties) {

                SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();

                requestFactory.setConnectTimeout(
                                properties.getConnectTimeout());

                requestFactory.setReadTimeout(
                                properties.getReadTimeout());

                return builder
                                .baseUrl(properties.getBaseUrl())
                                .requestFactory(requestFactory)
                                .build();
        }
}