package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.dto.ApiDtos.SearchMetadata;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class SemanticBookSearch {
    private final BookSearchIndex index;
    private final EmbeddingGateway gateway;
    private final SemanticSearchProperties properties;
    private final Map<String, CachedQuery> queries = new LinkedHashMap<>(256, 0.75f, true);

    public SemanticBookSearch(BookSearchIndex index, EmbeddingGateway gateway, SemanticSearchProperties properties) {
        this.index = index;
        this.gateway = gateway;
        this.properties = properties;
    }

    public int maxBooks() {
        return properties.maxBooks();
    }

    public boolean configured() {
        return "READY".equals(gateway.configurationStatus());
    }

    public Result search(String query, List<BookResponse> books) {
        if (!configured())
            return fallback(gateway.configurationStatus());
        if (books.size() > properties.maxBooks())
            return fallback("INDEX_LIMIT");
        if (books.isEmpty())
            return new Result(List.of(), new SearchMetadata("hybrid", "READY", "Tìm theo ý nghĩa và từ khóa."));
        var vectors = index.vectorsFor(books);
        if (vectors.isEmpty())
            return fallback("READY".equals(index.status()) ? "INDEXING" : index.status());
        try {
            var vector = queryVector(query);
            var result = HybridSearchRanker.rank(query, books, vectors.get(), vector, properties.minSimilarity());
            return new Result(result, new SearchMetadata("hybrid", "READY", "Tìm theo ý nghĩa và từ khóa."));
        } catch (RuntimeException e) {
            return fallback("UNAVAILABLE");
        }
    }

    public Result fallback(String status) {
        String message = switch (status) {
            case "INDEXING" -> "Đang chuẩn bị tìm kiếm theo ý nghĩa. Hiện hiển thị kết quả theo từ khóa.";
            case "UNAVAILABLE", "INDEX_LIMIT" -> "Tìm kiếm theo ý nghĩa tạm chưa sẵn sàng. Hiện hiển thị kết quả theo từ khóa.";
            default -> "Kết quả tìm theo từ khóa.";
        };
        return new Result(List.of(), new SearchMetadata("keyword", status, message));
    }

    private float[] queryVector(String text) {
        String key = text.strip().replaceAll("\\s+", " ");
        long now = System.currentTimeMillis();
        synchronized (queries) {
            var cached = queries.get(key);
            if (cached != null && cached.expiresAt() > now)
                return cached.vector();
        }
        float[] vector = gateway.embed(List.of(key), "RETRIEVAL_QUERY").get(0);
        if (!GeminiEmbeddingModel.valid(vector, properties.dimensions()))
            throw new IllegalStateException("Invalid query embedding");
        synchronized (queries) {
            queries.put(key, new CachedQuery(vector, now + properties.queryCacheSeconds() * 1000L));
            while (queries.size() > 256)
                queries.remove(queries.keySet().iterator().next());
        }
        return vector;
    }

    public record Result(List<BookResponse> books, SearchMetadata metadata) {
        public boolean hybrid() {
            return "hybrid".equals(metadata.mode());
        }
    }

    private record CachedQuery(float[] vector, long expiresAt) {
    }
}
