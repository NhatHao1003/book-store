package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.repository.BookRepository;
import com.bookstore.mapper.CatalogMapper;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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

//tạo và đồng bộ vector
@Component
public class SearchIndexService {
    private static final Logger log = LoggerFactory.getLogger(SearchIndexService.class);
    private final BookRepository books;
    private final CatalogMapper mapper;
    private final TransactionTemplate read;
    private volatile State state = new State("INDEXING", 0);
    private final VectorStore store;
    private final JdbcTemplate jdbc;
    private final SearchConfiguration.Properties properties;

    public SearchIndexService(BookRepository books, CatalogMapper mapper,
                              PlatformTransactionManager transactions, ObjectProvider<VectorStore> stores,
                              JdbcTemplate jdbc, SearchConfiguration.Properties properties) {
        this.books = books;
        this.mapper = mapper;
        this.read = new TransactionTemplate(transactions);
        this.read.setReadOnly(true);
        this.store = stores.getIfAvailable();
        this.jdbc = jdbc;
        this.properties = properties;
    }

    public State state() {
        return state;
    }

    @Scheduled(initialDelayString = "${app.search.semantic.initial-delay-ms:5000}",
            fixedDelayString = "${app.search.semantic.refresh-ms:60000}")
    public synchronized void refresh() {
        if (!properties.enabled() || store == null) {
            return;
        }
        state = new State("INDEXING", 0);
        try {
            // Đóng transaction snapshot trước khi gọi Gemini.
            var snapshot = read.execute(status -> books.findByStatusOrderByIdAsc("ACTIVE",
                    Pageable.unpaged()).stream().map(mapper::book).toList());
            var existing = entries();
            var activeIds = new HashSet<String>();
            var changed = new ArrayList<Document>();
            for (var book : snapshot) {
                String id = documentId(book.id());
                activeIds.add(id);
                var stored = existing.get(id);
                if (stored == null || !hash(book).equals(stored.hash())) {
                    // Document = text để embedding + metadata để liên kết về sách thật.
                    changed.add(Document.builder().id(id).text(text(book))
                            .metadata(Map.of("bookId", book.id(), "title", book.title(),
                                    "contentHash", hash(book))).build());
                }
            }
            var removed = existing.keySet().stream().filter(id -> !activeIds.contains(id)).toList();
            for (int i = 0; i < changed.size(); i += 16) {
                store.add(changed.subList(i, Math.min(i + 16, changed.size())));
            }
            if (!removed.isEmpty()) {
                store.delete(removed);
            }
            state = new State("READY", snapshot.size());
        } catch (RuntimeException e) {
            state = new State("UNAVAILABLE", 0);
            log.warn("Vector index refresh deferred ({})", e.getClass().getSimpleName());
        }
    }

    private Map<String, Entry> entries() {
        // Chỉ đọc ID/hash nội dung, không tải mảng embedding vào RAM.
        var rows = jdbc.query("""
                SELECT id, JSON_VALUE(metadata, '$.contentHash')
                FROM book_search_vectors_gemini
                """, (rs, row) -> new Entry(rs.getString(1), rs.getString(2)));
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
        // Một văn bản đại diện đầy đủ thông tin sách để tìm theo nhu cầu.
        String value = "Tên sách: " + book.title()
                + "\nTác giả: " + Objects.toString(book.author(), "")
                + "\nNhà xuất bản: " + Objects.toString(book.publisher(), "")
                + "\nThể loại: " + Objects.toString(book.category(), "")
                + "\nNội dung: " + description;
        int end = value.offsetByCodePoints(0, Math.min(value.codePointCount(0, value.length()), 1500));
        return value.substring(0, end);
    }

    String hash(BookResponse book) {
        try {
            String input = book.title() + "\n" + text(book);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private record Entry(String id, String hash) {
    }

    public record State(String status, int count) {
    }
}
