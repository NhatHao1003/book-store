package com.bookstore.search;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.*;

import java.util.List;
import java.util.concurrent.Semaphore;

/** Giữ nguyên API Spring AI, chỉ bổ sung quy tắc retrieval của EmbeddingGemma. */
public final class BookEmbeddingModel implements EmbeddingModel {
    private final EmbeddingModel ollama;
    private final SemanticSearchProperties properties;
    private final Semaphore calls = new Semaphore(2);
    private volatile long blockedUntil;

    public BookEmbeddingModel(EmbeddingModel ollama, SemanticSearchProperties properties) {
        this.ollama = ollama;
        this.properties = properties;
    }

    @Override
    public String getEmbeddingContent(Document document) {
        // VectorStore.add() dùng hàm này cho từng sách trước khi tạo embedding theo lô.
        return "title: " + document.getMetadata().getOrDefault("title", "none")
                + " | text: " + document.getText();
    }

    @Override
    public float[] embed(Document document) {
        return call(new EmbeddingRequest(List.of(getEmbeddingContent(document)), null))
                .getResult().getOutput();
    }

    @Override
    public float[] embed(String query) {
        // VectorStore.similaritySearch() gọi overload này cho câu tìm, không phải sách.
        return call(new EmbeddingRequest(List.of("task: search result | query: " + query), null))
                .getResult().getOutput();
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        if (System.currentTimeMillis() < blockedUntil || !calls.tryAcquire()) {
            throw new IllegalStateException("Embedding is temporarily busy");
        }
        try {
            var response = ollama.call(request);
            if (response.getResults().size() != request.getInstructions().size()) {
                throw new IllegalStateException("Unexpected embedding count");
            }
            for (var embedding : response.getResults()) {
                validate(embedding.getOutput());
            }
            return response;
        } catch (RuntimeException e) {
            blockedUntil = System.currentTimeMillis() + properties.cooldownSeconds() * 1000L;
            // Không đưa response của provider hoặc nội dung câu tìm vào log/lỗi public.
            throw new IllegalStateException("Embedding is temporarily unavailable");
        } finally {
            calls.release();
        }
    }

    private void validate(float[] vector) {
        if (vector == null || vector.length != dimensions()) {
            throw new IllegalStateException("Unexpected embedding dimensions");
        }
        double norm = 0;
        for (float value : vector) {
            if (!Float.isFinite(value)) {
                throw new IllegalStateException("Invalid embedding value");
            }
            norm += (double) value * value;
        }
        if (norm == 0) {
            throw new IllegalStateException("Empty embedding");
        }
    }

    @Override
    public int dimensions() {
        return properties.dimensions();
    }
}
