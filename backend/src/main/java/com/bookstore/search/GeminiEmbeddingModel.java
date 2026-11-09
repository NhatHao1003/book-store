package com.bookstore.search;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.*;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Spring AI adapter for Gemini's REST API with explicit retrieval task types. */
public final class GeminiEmbeddingModel implements EmbeddingModel {
    private final RestClient client;
    private final String model;
    private final int dimensions;

    public GeminiEmbeddingModel(RestClient client, String model, int dimensions) {
        this.client = client;
        this.model = model;
        this.dimensions = dimensions;
    }

    @Override
    public float[] embed(Document document) {
        return embed(document.getText());
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        var texts = request.getInstructions();
        if (texts == null || texts.isEmpty() || texts.size() > 16)
            throw new IllegalArgumentException("Embedding batch must contain 1 to 16 texts");

        String task = request.getOptions() instanceof GeminiEmbeddingOptions options
                ? options.taskType() : "RETRIEVAL_DOCUMENT";
        var requests = texts.stream().map(text -> {
            if (text == null || text.isBlank())
                throw new IllegalArgumentException("Embedding input is empty");
            return Map.of(
                    "model", "models/" + model,
                    "content", Map.of("parts", List.of(Map.of("text", text))),
                    "taskType", task,
                    "outputDimensionality", dimensions);
        }).toList();

        var response = client.post()
                .uri("/v1beta/models/{model}:batchEmbedContents", model)
                .body(Map.of("requests", requests))
                .retrieve().body(BatchResponse.class);
        if (response == null || response.embeddings() == null || response.embeddings().size() != texts.size())
            throw new IllegalStateException("Invalid embedding batch response");

        var result = new ArrayList<Embedding>();
        for (int i = 0; i < response.embeddings().size(); i++) {
            float[] vector = response.embeddings().get(i).values();
            if (!valid(vector, dimensions))
                throw new IllegalStateException("Invalid embedding vector");
            result.add(new Embedding(vector, i));
        }
        return new EmbeddingResponse(result);
    }

    static boolean valid(float[] vector, int dimensions) {
        if (vector == null || vector.length != dimensions)
            return false;
        double norm = 0;
        for (float value : vector) {
            if (!Float.isFinite(value))
                return false;
            norm += (double) value * value;
        }
        return norm > 0;
    }

    public record BatchResponse(List<VectorResponse> embeddings) {
    }

    public record VectorResponse(float[] values) {
    }
}
