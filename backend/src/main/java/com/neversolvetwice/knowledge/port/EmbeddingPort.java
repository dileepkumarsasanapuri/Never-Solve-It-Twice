package com.neversolvetwice.knowledge.port;

import com.neversolvetwice.knowledge.model.EmbeddingResult;

public interface EmbeddingPort {

    EmbeddingResult embed(String text);

    String providerName();

    String modelName();
}