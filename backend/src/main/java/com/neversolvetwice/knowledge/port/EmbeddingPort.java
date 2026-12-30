package com.neversolvetwice.knowledge.port;

import com.neversolvetwice.knowledge.model.EmbeddingResult;

public interface EmbeddingPort {

    EmbeddingResult embed(String text);

    default EmbeddingResult embedQuery(String query) {
        return embed(query);
    }

    default EmbeddingResult embedDocument(String document) {
        return embed(document);
    }

    String providerName();

    String modelName();
}