package com.neversolvetwice.issue.worker.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AiWorkerProperties.class)
public class AiWorkerPropertiesConfig {
}