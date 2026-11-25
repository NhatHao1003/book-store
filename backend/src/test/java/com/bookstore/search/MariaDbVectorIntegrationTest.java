package com.bookstore.search;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.mariadb.MariaDBVectorStore;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Opt-in: database test riêng, model giả để không tốn API key. */
@EnabledIfEnvironmentVariable(named = "VECTOR_TEST_DB_URL", matches = ".+")
class MariaDbVectorIntegrationTest {
    @Test
    void persistsAndSearchesVectorsInDedicatedDatabase() {
        String url = System.getenv("VECTOR_TEST_DB_URL");
        var uri = java.net.URI.create(url.substring(5));
        if (!List.of("localhost", "127.0.0.1").contains(uri.getHost())
                || !"/ecobook_vector_test".equals(uri.getPath()) || !url.startsWith("jdbc:mariadb://")) {
            throw new IllegalStateException("Chỉ dùng ecobook_vector_test trên localhost.");
        }
        var datasource = new DriverManagerDataSource(url, System.getenv("VECTOR_TEST_DB_USER"),
                System.getenv("VECTOR_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V2__gemini_search_vectors.sql")).execute(datasource);
        var jdbc = new JdbcTemplate(datasource);
        float[] vector = new float[768];
        vector[0] = 1;
        var model = mock(EmbeddingModel.class);
        when(model.getEmbeddingContent(any())).thenAnswer(call -> ((Document) call.getArgument(0)).getText());
        when(model.call(any())).thenReturn(new EmbeddingResponse(List.of(new Embedding(vector, 0))));
        when(model.embed(any(String.class))).thenReturn(vector);
        var store = MariaDBVectorStore.builder(jdbc, model).vectorTableName(SearchConfiguration.VECTOR_TABLE)
                .dimensions(768).initializeSchema(false).schemaValidation(false)
                .distanceType(MariaDBVectorStore.MariaDBDistanceType.COSINE).build();
        String id = UUID.randomUUID().toString();
        try {
            store.add(List.of(Document.builder().id(id).text("Học Java").metadata(Map.of("bookId", 123)).build()));
            var result = store.similaritySearch(SearchRequest.builder().query("Java").topK(100).similarityThreshold(0.9).build());
            assertTrue(result.stream().anyMatch(document -> document.getId().equals(id)));
        } finally {
            store.delete(List.of(id));
        }
    }
}
