package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.dto.ApiDtos.SearchMetadata;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class SemanticBookSearch {
    private final BookSearchIndex index;
    private final VectorStore store;
    private final SemanticSearchProperties properties;

    public SemanticBookSearch(BookSearchIndex index, ObjectProvider<VectorStore> stores,
                              SemanticSearchProperties properties) {
        this.index = index;
        this.store = stores.getIfAvailable();
        this.properties = properties;
    }

    public int maxBooks() {
        return properties.maxBooks();
    }

    public boolean configured() {
        return properties.enabled() && store != null;
    }

    public Result search(String query, List<BookResponse> books) {
        if (!configured()) {
            return fallback("DISABLED");
        }
        if (books.size() > properties.maxBooks()) {
            return fallback("INDEX_LIMIT");
        }
        if (books.isEmpty()) {
            // Bộ lọc đã loại hết sách: không gọi Ollama và không báo đã tìm bằng vector.
            return fallback("NO_CANDIDATES");
        }
        try {
            var state = index.check(books);
            if (!"READY".equals(state.status())) {
                return fallback(state.status());
            }
            // Spring AI embedding câu tìm qua Ollama, MariaDB tính độ gần vector.
            // K bao phủ chỉ mục nhỏ hiện tại để lọc/phân trang không hụt vì topK quá thấp.
            var documents = store.similaritySearch(SearchRequest.builder().query(query)
                    .topK(Math.max(1, state.count())).similarityThreshold(properties.minSimilarity()).build());
            var candidates = new HashMap<String, Integer>();
            books.forEach(book -> candidates.put(BookSearchIndex.documentId(book.id()), book.id()));
            var scores = new HashMap<Integer, Double>();
            for (var document : documents) {
                Integer id = candidates.get(document.getId());
                if (id != null && document.getScore() != null && Double.isFinite(document.getScore())) {
                    scores.put(id, document.getScore());
                }
            }
            return ready(HybridSearchRanker.rank(query, books, scores));
        } catch (RuntimeException e) {
            // Bảng chưa tạo, Ollama dừng hoặc truy vấn lỗi: catalog vẫn tìm được bằng SQL.
            return fallback("UNAVAILABLE");
        }
    }

    private Result ready(List<BookResponse> books) {
        return new Result(books, new SearchMetadata("hybrid", "READY", "Tìm theo ý nghĩa và từ khóa."));
    }

    public Result fallback(String status) {
        String message = switch (status) {
            case "INDEXING" -> "Đang chuẩn bị tìm kiếm theo ý nghĩa. Hiện hiển thị kết quả theo từ khóa.";
            case "UNAVAILABLE", "INDEX_LIMIT" -> "Tìm kiếm theo ý nghĩa tạm chưa sẵn sàng. Hiện hiển thị kết quả theo từ khóa.";
            default -> "Kết quả tìm theo từ khóa.";
        };
        return new Result(List.of(), new SearchMetadata("keyword", status, message));
    }

    public record Result(List<BookResponse> books, SearchMetadata metadata) {
        public boolean hybrid() {
            return "hybrid".equals(metadata.mode());
        }
    }
}
