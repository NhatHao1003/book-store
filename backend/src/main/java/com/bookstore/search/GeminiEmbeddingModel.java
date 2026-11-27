package com.bookstore.search;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.time.Clock;
import com.bookstore.ai.AiStatusService;

/** Spring AI quản lý Document/VectorStore; adapter này yêu cầu Google tạo vector. */
//chuyển vb thành vector
public final class GeminiEmbeddingModel implements EmbeddingModel {
    public static final String MODEL = "models/gemini-embedding-001";
    private final RestClient client;
    private final RestClient queryClient;
    private final AiStatusService status;
    private final Clock clock;
    private final Map<CacheKey, CachedVector> queries = new LinkedHashMap<>();
    private record CacheKey(String model, int dimensions, String query) { }
    private record CachedVector(float[] vector, java.time.Instant expires) { }

    public GeminiEmbeddingModel(RestClient client,AiStatusService status) {
        this(client, client, status, Clock.systemUTC());
    }

    GeminiEmbeddingModel(RestClient queryClient, RestClient documentClient, AiStatusService status, Clock clock) {
        this.client = documentClient;
        this.queryClient = queryClient;
        this.status = status;
        this.clock = clock;
    }

    @Override
    public String getEmbeddingContent(Document document) {
        return document.getText();
    }

    @Override
    public float[] embed(Document document) {
        return call(new EmbeddingRequest(List.of(getEmbeddingContent(document)), null))
                .getResult().getOutput();
    }

    @Override
    public float[] embed(String query) {
        String trimmed = query.trim();
        var key = new CacheKey(MODEL, dimensions(), trimmed);
        synchronized (queries) {
            queries.entrySet().removeIf(entry -> !clock.instant().isBefore(entry.getValue().expires()));
            var cached = queries.get(key);
            if (cached != null) return cached.vector().clone();
        }
        var vector = embedTexts(List.of(trimmed), "RETRIEVAL_QUERY").getResult().getOutput();
        synchronized (queries) {
            if (queries.size() >= 256) queries.remove(queries.keySet().iterator().next());
            queries.put(key, new CachedVector(vector.clone(), clock.instant().plusSeconds(60)));
        }
        return vector;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        // VectorStore.add() gửi batch nội dung sách qua đường DOCUMENT.
        return embedTexts(request.getInstructions(), "RETRIEVAL_DOCUMENT");
    }

    private EmbeddingResponse embedTexts(List<String> texts, String taskType) {
        if (texts.isEmpty()) {
            return new EmbeddingResponse(List.of());
        }
        var requests = texts.stream().map(text -> Map.of(
                "model", MODEL,
                "content",
                Map.of("parts",
                        List.of(Map.of("text", text))),
                "taskType",
                taskType, "outputDimensionality",
                768)).toList();
        try {
            var transport = "RETRIEVAL_QUERY".equals(taskType) ? queryClient : client;
            var result = transport.post().uri("/v1beta/" + MODEL + ":batchEmbedContents")
                    .body(Map.of("requests", requests)).retrieve().body(BatchResponse.class);
            if (result == null || result.embeddings() == null || result.embeddings().size() != texts.size()) {
                throw new IllegalStateException("Gemini không trả đủ vector.");
            }
            var embeddings = new ArrayList<Embedding>();
            for (int i = 0; i < result.embeddings().size(); i++) {
                embeddings.add(new Embedding(normalize(result.embeddings().get(i).values()), i));
            }
            status.success("EMBEDDING");
            return new EmbeddingResponse(embeddings);
        } catch (RuntimeException e) {
            status.failure("EMBEDDING", "EMBEDDING_UNAVAILABLE");
            throw e;
        }
    }

    private float[] normalize(float[] vector) {
        if (vector == null || vector.length != dimensions()) {
            throw new IllegalStateException("Gemini phải trả vector 768 chiều.");
        }
        double squared = 0;
        for (float value : vector) {
            squared += (double) value * value;
        }
        if (!Double.isFinite(squared) || squared == 0) {
            throw new IllegalStateException("Vector Gemini không hợp lệ.");
        }
        double length = Math.sqrt(squared);
        for (int i = 0; i < vector.length; i++) {
            vector[i] = (float) (vector[i] / length);
        }
        return vector;
    }

    @Override
    public int dimensions() {
        return 768;
    }

    record BatchResponse(List<Vector> embeddings) {
    }

    record Vector(float[] values) {
    }
}
