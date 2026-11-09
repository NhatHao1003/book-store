package com.bookstore.search;

import org.springframework.ai.embedding.EmbeddingOptions;

public record GeminiEmbeddingOptions(String taskType) implements EmbeddingOptions {
    public GeminiEmbeddingOptions {
        if (!"RETRIEVAL_DOCUMENT".equals(taskType) && !"RETRIEVAL_QUERY".equals(taskType))
            throw new IllegalArgumentException("Unsupported embedding task");
    }

    @Override
    public String getModel() {
        return null;
    }

    @Override
    public Integer getDimensions() {
        return null;
    }
}
