package com.neversolvetwice.knowledge.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(KnowledgeWorkerProperties.class)
public class KnowledgeWorkerPropertiesConfig {
}
