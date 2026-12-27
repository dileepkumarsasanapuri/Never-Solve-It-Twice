package com.neversolvetwice.knowledge.model;

import java.util.List;

public record EmbeddingResult(List<Double> values) {

    public EmbeddingResult {
        if (values == null || values.isEmpty()) {
            throw new IllegalArgumentException(
                    "Embedding values must not be null or empty.");
        }

        for (Double value : values) {
            if (value == null || !Double.isFinite(value)) {
                throw new IllegalArgumentException(
                        "Embedding values must be finite numbers.");
            }
        }

        values = List.copyOf(values);
    }

    public int dimensions() {
        return values.size();
    }
}