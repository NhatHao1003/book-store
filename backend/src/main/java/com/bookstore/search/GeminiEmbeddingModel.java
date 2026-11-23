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
import com.bookstore.ai.AiStatusService;

/** Spring AI quản lý Document/VectorStore; adapter này yêu cầu Google tạo vector. */
//chuyển vb thành vector
public final class GeminiEmbeddingModel implements EmbeddingModel {
    public static final String MODEL = "models/gemini-embedding-001";
    private final RestClient client;
    private final AiStatusService status;

    public GeminiEmbeddingModel(RestClient client,AiStatusService status) {
        this.client = client;
        this.status=status;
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
        return embedTexts(List.of(query), "RETRIEVAL_QUERY").getResult().getOutput();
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
            var result = client.post().uri("/v1beta/" + MODEL + ":batchEmbedContents")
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
