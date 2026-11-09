package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Component
public class BookSearchIndex {
    private static final Logger log = LoggerFactory.getLogger(BookSearchIndex.class);
    private final SearchCatalog catalog;
    private final VectorStore store;
    private final JdbcTemplate jdbc;
    private final SemanticSearchProperties properties;
    private volatile boolean catalogLimitExceeded;

    public BookSearchIndex(SearchCatalog catalog, ObjectProvider<VectorStore> stores,
                           JdbcTemplate jdbc, SemanticSearchProperties properties) {
        this.catalog = catalog;
        this.store = stores.getIfAvailable();
        this.jdbc = jdbc;
        this.properties = properties;
    }

    public State check(List<BookResponse> books) {
        if (catalogLimitExceeded) {
            return new State("INDEX_LIMIT", 0);
        }
        var entries = entries();
        if (entries.size() > properties.maxBooks()) {
            return new State("INDEX_LIMIT", 0);
        }
        if (entries.values().stream().anyMatch(entry -> !properties.signature().equals(entry.signature()))) {
            return new State("INDEXING", 0);
        }
        for (var book : books) {
            var stored = entries.get(documentId(book.id()));
            if (stored == null || !hash(book).equals(stored.hash())) {
                return new State("INDEXING", 0);
            }
        }
        return new State("READY", entries.size());
    }

    @Scheduled(initialDelayString = "${app.search.semantic.initial-delay-ms:5000}",
            fixedDelayString = "${app.search.semantic.refresh-ms:60000}")
    public synchronized void refresh() {
        if (!properties.enabled() || store == null) {
            return;
        }
        try {
            // Snapshot kết thúc transaction đọc trước khi Spring AI gọi Ollama.
            var books = catalog.snapshot(properties.maxBooks());
            catalogLimitExceeded = books.size() > properties.maxBooks();
            if (catalogLimitExceeded) {
                return;
            }
            var existing = entries();
            var activeIds = new HashSet<String>();
            var changed = new ArrayList<Document>();
            for (var book : books) {
                String id = documentId(book.id());
                activeIds.add(id);
                var stored = existing.get(id);
                if (stored == null || !hash(book).equals(stored.hash())
                        || !properties.signature().equals(stored.signature())) {
                    // Document = text để embedding + metadata để liên kết về sách thật.
                    changed.add(Document.builder().id(id).text(text(book))
                            .metadata(Map.of("bookId", book.id(), "title", book.title(),
                                    "contentHash", hash(book), "modelSignature", properties.signature())).build());
                }
            }
            var removed = existing.keySet().stream().filter(id -> !activeIds.contains(id)).toList();
            if (!removed.isEmpty()) {
                store.delete(removed);
            }
            for (int start = 0; start < changed.size(); start += 16) {
                // Spring AI tạo vector qua EmbeddingModel rồi upsert theo ID vào MariaDB.
                // Lô đã ghi thành công được giữ lại nếu lô sau lỗi; lần quét sau chỉ làm phần thiếu.
                store.add(changed.subList(start, Math.min(start + 16, changed.size())));
            }
        } catch (RuntimeException e) {
            log.warn("Vector index refresh deferred ({})", e.getClass().getSimpleName());
        }
    }

    private Map<String, Entry> entries() {
        // Chỉ đọc ID/hash/signature, không tải mảng embedding vào RAM.
        var rows = jdbc.query("""
                SELECT id, JSON_VALUE(metadata, '$.contentHash'), JSON_VALUE(metadata, '$.modelSignature')
                FROM book_search_vectors LIMIT ?
                """, (rs, row) -> new Entry(rs.getString(1), rs.getString(2), rs.getString(3)),
                properties.maxBooks() + 1);
        var result = new HashMap<String, Entry>();
        rows.forEach(entry -> result.put(entry.id(), entry));
        return result;
    }

    public static String documentId(int bookId) {
        return UUID.nameUUIDFromBytes(("bookstore:book:" + bookId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    public static String text(BookResponse book) {
        String description = Objects.toString(book.description(), "")
                .replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").strip();
        String value = "Tên sách: " + book.title()
                + "\nTác giả: " + Objects.toString(book.author(), "")
                + "\nNhà xuất bản: " + Objects.toString(book.publisher(), "")
                + "\nThể loại: " + book.category()
                + "\nNội dung: " + description;
        int end = value.offsetByCodePoints(0, Math.min(value.codePointCount(0, value.length()), 1500));
        return value.substring(0, end);
    }

    String hash(BookResponse book) {
        try {
            String input = properties.signature() + "\n" + book.title() + "\n" + text(book);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private record Entry(String id, String hash, String signature) {
    }

    public record State(String status, int count) {
    }
}
