package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.bookstore.search.HybridSearchRankerTest.book;
import static org.junit.jupiter.api.Assertions.*;

class BookSearchIndexTest {
    @TempDir
    Path directory;

    static SemanticSearchProperties properties(Path file) {
        return new SemanticSearchProperties(true, "gemini-embedding-001", 128, file,
                0.55, 5000, 60000, 300, 60, 60);
    }

    static final class FakeModel implements EmbeddingModel {
        int documents;
        int queries;
        boolean fail;
        Runnable afterQuery = () -> {};

        public float[] embed(Document document) {
            return embed(document.getText());
        }

        public EmbeddingResponse call(EmbeddingRequest request) {
            if (fail)
                throw new IllegalStateException("Fixture service failure");
            if (((GeminiEmbeddingOptions) request.getOptions()).taskType().equals("RETRIEVAL_DOCUMENT"))
                documents += request.getInstructions().size();
            else {
                queries += request.getInstructions().size();
                afterQuery.run();
            }
            var result = new ArrayList<Embedding>();
            for (int i = 0; i < request.getInstructions().size(); i++) {
                float[] vector = new float[128];
                vector[0] = 1;
                result.add(new Embedding(vector, i));
            }
            return new EmbeddingResponse(result);
        }
    }

    static final class Catalog extends SearchCatalog {
        List<BookResponse> books = List.of();

        Catalog() {
            super(null, null);
        }

        @Override
        public List<BookResponse> snapshot(int limit) {
            return books;
        }
    }

    @Test
    void persistsVectorsReusesUnchangedBooksAndRebuildsChangedDescriptions() {
        var catalog = new Catalog();
        catalog.books = List.of(book(1, "Thói quen xanh", "Nội dung đầu tiên"));
        var model = new FakeModel();
        var settings = properties(directory.resolve("books.json"));
        var gateway = new EmbeddingGateway(model, settings, "fixture-key");
        var index = new BookSearchIndex(catalog, gateway, settings, new ObjectMapper());
        index.refresh();
        index.refresh();
        assertEquals(1, model.documents);
        assertTrue(Files.isRegularFile(settings.indexFile()));

        var restarted = new BookSearchIndex(catalog, gateway, settings, new ObjectMapper());
        restarted.refresh();
        assertEquals(1, model.documents);
        assertTrue(restarted.vectorsFor(catalog.books).isPresent());

        catalog.books = List.of(book(1, "Thói quen xanh", "Nội dung đã cập nhật"));
        assertTrue(restarted.vectorsFor(catalog.books).isEmpty());
        restarted.refresh();
        assertEquals(2, model.documents);
        assertTrue(restarted.vectorsFor(catalog.books).isPresent());
    }

    @Test
    void cachesQueriesAndFallsBackWhenProviderFails() {
        var catalog = new Catalog();
        catalog.books = List.of(book(1, "Thói quen xanh", "Bớt trì hoãn"));
        var model = new FakeModel();
        var settings = properties(directory.resolve("books.json"));
        var gateway = new EmbeddingGateway(model, settings, "fixture-key");
        var index = new BookSearchIndex(catalog, gateway, settings, new ObjectMapper());
        var search = new SemanticBookSearch(index, gateway, settings);
        assertEquals("INDEXING", search.search("bớt trì hoãn", catalog.books).metadata().status());
        index.refresh();
        assertTrue(search.search("bớt trì hoãn", catalog.books).hybrid());
        assertTrue(search.search("bớt trì hoãn", catalog.books).hybrid());
        assertEquals(1, model.queries);

        model.fail = true;
        var failed = search.search("tập trung hơn", catalog.books);
        assertFalse(failed.hybrid());
        assertEquals("UNAVAILABLE", failed.metadata().status());
    }

    @Test
    void recoversFromCorruptCacheAndMissingKeyDoesNotCallModel() throws Exception {
        var file = directory.resolve("books.json");
        Files.writeString(file, "broken JSON");
        var catalog = new Catalog();
        catalog.books = List.of(book(1, "Sách", "Nội dung"));
        var model = new FakeModel();
        var settings = properties(file);
        var gateway = new EmbeddingGateway(model, settings, "");
        var index = new BookSearchIndex(catalog, gateway, settings, new ObjectMapper());
        index.refresh();
        assertEquals("MISSING_KEY", index.status());
        assertEquals(0, model.documents);
    }

    @Test
    void changingPriceAndStockDoesNotReembedTheBook() {
        var catalog = new Catalog();
        var original = book(1, "Sách", "Nội dung");
        catalog.books = List.of(original);
        var model = new FakeModel();
        var settings = properties(directory.resolve("books.json"));
        var gateway = new EmbeddingGateway(model, settings, "fixture-key");
        var index = new BookSearchIndex(catalog, gateway, settings, new ObjectMapper());
        index.refresh();
        catalog.books = List.of(new BookResponse(original.id(), original.title(), original.author(),
                original.publisher(), original.category(), original.categoryId(), original.price().add(java.math.BigDecimal.TEN),
                original.originalPrice(), 0, original.coverUrl(), original.rating(), original.description(), false, false));
        index.refresh();
        assertEquals(1, model.documents);
        assertTrue(index.vectorsFor(catalog.books).isPresent());
    }

    @Test
    void resumesSuccessfulBatchesAfterTheRequestBudgetIsExhausted() {
        var catalog = new Catalog();
        catalog.books = java.util.stream.IntStream.rangeClosed(1, 17)
                .mapToObj(id -> book(id, "Sách " + id, "Nội dung")).toList();
        var model = new FakeModel();
        var base = properties(directory.resolve("books.json"));
        var limited = new SemanticSearchProperties(true, base.model(), base.dimensions(), base.indexFile(),
                base.minSimilarity(), base.maxBooks(), base.refreshMs(), base.queryCacheSeconds(), 1, 60);
        var firstGateway = new EmbeddingGateway(model, limited, "fixture-key");
        var index = new BookSearchIndex(catalog, firstGateway, limited, new ObjectMapper());
        index.refresh();
        assertEquals(16, model.documents);
        assertEquals("UNAVAILABLE", index.status());
        assertTrue(index.vectorsFor(catalog.books).isEmpty());

        var nextWindow = new EmbeddingGateway(model, limited, "fixture-key");
        var resumed = new BookSearchIndex(catalog, nextWindow, limited, new ObjectMapper());
        resumed.refresh();
        assertEquals(17, model.documents);
        assertEquals("READY", resumed.status());
        assertTrue(resumed.vectorsFor(catalog.books).isPresent());
    }
}
