package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Component
public class BookSearchIndex {
    private static final Logger log = LoggerFactory.getLogger(BookSearchIndex.class);
    private final SearchCatalog catalog;
    private final EmbeddingGateway gateway;
    private final SemanticSearchProperties properties;
    private final ObjectMapper json;
    private volatile Map<Integer, Entry> entries = Map.of();
    private volatile String status = "INDEXING";

    public BookSearchIndex(SearchCatalog catalog, EmbeddingGateway gateway,
                           SemanticSearchProperties properties, ObjectMapper json) {
        this.catalog = catalog;
        this.gateway = gateway;
        this.properties = properties;
        this.json = json;
        load();
    }

    public String status() {
        String configured = gateway.configurationStatus();
        return "READY".equals(configured) ? status : configured;
    }

    public Optional<Map<Integer, float[]>> vectorsFor(List<BookResponse> books) {
        var snapshot = entries;
        var result = new HashMap<Integer, float[]>();
        for (var book : books) {
            var entry = snapshot.get(book.id());
            if (entry == null || !entry.hash().equals(hash(book)))
                return Optional.empty();
            result.put(book.id(), entry.vector());
        }
        return Optional.of(result);
    }

    @Scheduled(initialDelayString = "${app.search.semantic.initial-delay-ms:5000}",
            fixedDelayString = "${app.search.semantic.refresh-ms:60000}")
    public synchronized void refresh() {
        if (!"READY".equals(gateway.configurationStatus()))
            return;
        try {
            var books = catalog.snapshot(properties.maxBooks());
            if (books.size() > properties.maxBooks()) {
                status = "INDEX_LIMIT";
                return;
            }
            var next = new LinkedHashMap<Integer, Entry>();
            var missing = new ArrayList<BookResponse>();
            for (var book : books) {
                String hash = hash(book);
                var cached = entries.get(book.id());
                if (cached != null && hash.equals(cached.hash()))
                    next.put(book.id(), cached);
                else
                    missing.add(book);
            }

            boolean changed = entries.size() != next.size() || !missing.isEmpty();
            entries = Map.copyOf(next);

            for (int start = 0; start < missing.size(); start += 16) {
                var batch = missing.subList(start, Math.min(start + 16, missing.size()));
                var vectors = gateway.embed(batch.stream().map(BookSearchIndex::text).toList(), "RETRIEVAL_DOCUMENT");
                if (vectors.size() != batch.size())
                    throw new IllegalStateException("Invalid document batch size");
                for (int i = 0; i < batch.size(); i++) {
                    if (!GeminiEmbeddingModel.valid(vectors.get(i), properties.dimensions()))
                        throw new IllegalStateException("Invalid document vector");
                    var book = batch.get(i);
                    next.put(book.id(), new Entry(hash(book), vectors.get(i)));
                }
                entries = Map.copyOf(next);
            }

            status = "READY";
            if (changed)
                save();
        } catch (RuntimeException e) {
            status = "UNAVAILABLE";
            if (!entries.isEmpty())
                save();
            log.warn("Search index refresh deferred ({})", e.getClass().getSimpleName());
        }
    }

    public static String text(BookResponse book) {
        String description = Objects.toString(book.description(), "")
                .replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").strip();
        String value = "Tên sách: " + book.title()
                + "\nTác giả: " + Objects.toString(book.author(), "")
                + "\nNhà xuất bản: " + Objects.toString(book.publisher(), "")
                + "\nThể loại: " + book.category()
                + "\nNội dung: " + description;
        // One short document per book; avoids sending whole books or long HTML.
        int end = value.offsetByCodePoints(0, Math.min(value.codePointCount(0, value.length()), 1500));
        return value.substring(0, end);
    }

    private String hash(BookResponse book) {
        try {
            byte[] bytes = (properties.signature() + "\n" + text(book)).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable");
        }
    }

    private void load() {
        Path file = properties.indexFile().toAbsolutePath().normalize();
        if (!Files.isRegularFile(file))
            return;
        try {
            if (Files.size(file) > 64L * 1024 * 1024)
                return;
            var stored = json.readValue(file.toFile(), StoredIndex.class);
            if (!properties.signature().equals(stored.signature()) || stored.entries() == null
                    || stored.entries().size() > properties.maxBooks())
                return;
            if (stored.entries().values().stream().allMatch(entry -> entry != null && entry.hash() != null
                    && GeminiEmbeddingModel.valid(entry.vector(), properties.dimensions())))
                entries = Map.copyOf(stored.entries());
        } catch (IOException | RuntimeException e) {
            log.warn("Search index cache ignored ({})", e.getClass().getSimpleName());
        }
    }

    private void save() {
        Path temporary = null;
        try {
            Path file = properties.indexFile().toAbsolutePath().normalize();
            Files.createDirectories(file.getParent());
            temporary = Files.createTempFile(file.getParent(), "books-", ".tmp");
            json.writeValue(temporary.toFile(), new StoredIndex(properties.signature(), entries));
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.warn("Search index kept in memory; cache write failed ({})", e.getClass().getSimpleName());
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // A leftover temporary cache does not affect catalog availability.
                }
            }
        }
    }

    public record Entry(String hash, float[] vector) {
    }

    public record StoredIndex(String signature, Map<Integer, Entry> entries) {
    }
}
