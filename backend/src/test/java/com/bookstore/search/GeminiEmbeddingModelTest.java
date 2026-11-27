package com.bookstore.search;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GeminiEmbeddingModelTest {
    @Test
    void queryAndIndexingUseTheirOwnHttpClients() throws Exception {
        var queryBuilder = RestClient.builder().baseUrl("http://query.local");
        var documentBuilder = RestClient.builder().baseUrl("http://document.local");
        var queryServer = MockRestServiceServer.bindTo(queryBuilder).build();
        var documentServer = MockRestServiceServer.bindTo(documentBuilder).build();
        float[] vector = new float[768]; vector[0] = 1;
        var json = new ObjectMapper().writeValueAsString(Map.of("embeddings", List.of(Map.of("values", vector))));
        queryServer.expect(requestTo("http://query.local/v1beta/" + GeminiEmbeddingModel.MODEL + ":batchEmbedContents"))
                .andExpect(jsonPath("$.requests[0].taskType").value("RETRIEVAL_QUERY"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        documentServer.expect(requestTo("http://document.local/v1beta/" + GeminiEmbeddingModel.MODEL + ":batchEmbedContents"))
                .andExpect(jsonPath("$.requests[0].taskType").value("RETRIEVAL_DOCUMENT"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        var model = new GeminiEmbeddingModel(queryBuilder.build(), documentBuilder.build(),
                new com.bookstore.ai.AiStatusService(), java.time.Clock.systemUTC());
        model.embed("same");
        model.embed(new Document("same"));
        queryServer.verify(); documentServer.verify();
    }
    @Test
    void cacheExpiresAndEvictsOldestAfter256Queries() throws Exception {
        var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        float[] vector = new float[768]; vector[0] = 1;
        var json = new ObjectMapper().writeValueAsString(Map.of("embeddings", List.of(Map.of("values", vector))));
        server.expect(org.springframework.test.web.client.ExpectedCount.times(260), anything())
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        var now = new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.EPOCH);
        var clock = new java.time.Clock() {
            public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
            public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
            public java.time.Instant instant() { return now.get(); }
        };
        var client = builder.build();
        var model = new GeminiEmbeddingModel(client, client, new com.bookstore.ai.AiStatusService(), clock);
        for (int i = 0; i < 257; i++) model.embed("query" + i);
        model.embed("query0"); // evicted
        now.set(java.time.Instant.EPOCH.plusSeconds(60));
        model.embed("query0"); // expired at TTL boundary
        model.call(new EmbeddingRequest(List.of("query0"), null)); // documents bypass query cache
        server.verify();
    }
    @Test
    void failuresAreNotCached() throws Exception {
        var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        float[] vector = new float[768]; vector[0] = 1;
        var json = new ObjectMapper().writeValueAsString(Map.of("embeddings", List.of(Map.of("values", vector))));
        server.expect(anything()).andRespond(withServerError());
        server.expect(anything()).andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        var model = new GeminiEmbeddingModel(builder.build(), new com.bookstore.ai.AiStatusService());
        assertThrows(RuntimeException.class, () -> model.embed("query"));
        assertEquals(1f, model.embed("query")[0]);
        assertEquals(1f, model.embed(" query ")[0]);
        server.verify();
    }
    @Test
    void cachesSuccessfulTrimmedQueryWithoutSharingMutableVectors() throws Exception {
        var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        float[] vector = new float[768];
        vector[0] = 1;
        var json = new ObjectMapper().writeValueAsString(Map.of("embeddings", List.of(Map.of("values", vector))));
        server.expect(anything()).andExpect(jsonPath("$.requests[0].content.parts[0].text").value("query"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        var model = new GeminiEmbeddingModel(builder.build(), new com.bookstore.ai.AiStatusService());
        var first = model.embed(" query ");
        first[0] = 42;
        assertEquals(1f, model.embed("query")[0]);
        server.verify();
    }
    @Test
    @SuppressWarnings("unchecked")
    void vectorStoreUsesDocumentBatchAndQueryPaths() throws Exception {
        var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        float[] vector = new float[768];
        vector[0] = 1;
        String json = new ObjectMapper().writeValueAsString(Map.of("embeddings", List.of(Map.of("values", vector))));
        server.expect(anything()).andExpect(jsonPath("$.requests[0].taskType").value("RETRIEVAL_DOCUMENT"))
                .andExpect(jsonPath("$.requests[0].content.parts[0].text").value("Sách Java"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        server.expect(anything()).andExpect(jsonPath("$.requests[0].taskType").value("RETRIEVAL_QUERY"))
                .andExpect(jsonPath("$.requests[0].content.parts[0].text").value("học lập trình"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        var jdbc = org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
        org.mockito.Mockito.when(jdbc.query(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(org.springframework.jdbc.core.RowMapper.class),
                org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(List.of());
        var store = org.springframework.ai.vectorstore.mariadb.MariaDBVectorStore.builder(jdbc,
                        new GeminiEmbeddingModel(builder.build(),new com.bookstore.ai.AiStatusService()))
                .vectorTableName(SearchConfiguration.VECTOR_TABLE).dimensions(768)
                .initializeSchema(false).schemaValidation(false).build();
        store.add(List.of(Document.builder().id(java.util.UUID.randomUUID().toString()).text("Sách Java")
                .metadata(Map.of("bookId", 1)).build()));
        store.similaritySearch(org.springframework.ai.vectorstore.SearchRequest.builder()
                .query("học lập trình").topK(1).build());
        server.verify();
    }

    @Test
    void documentBatchAndQueryUseDifferentTasksAndNormalize768Dimensions() throws Exception {
        var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com")
                .defaultHeader("x-goog-api-key", "test-key");
        var server = MockRestServiceServer.bindTo(builder).build();
        var model = new GeminiEmbeddingModel(builder.build(),new com.bookstore.ai.AiStatusService());
        float[] vector = new float[768];
        vector[0] = 3;
        vector[1] = 4;
        String response = new ObjectMapper().writeValueAsString(Map.of("embeddings",
                List.of(Map.of("values", vector), Map.of("values", vector))));
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-embedding-001:batchEmbedContents"))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(jsonPath("$.requests.length()").value(2))
                .andExpect(jsonPath("$.requests[0].model").value("models/gemini-embedding-001"))
                .andExpect(jsonPath("$.requests[0].content.parts[0].text").value("Sách Java"))
                .andExpect(jsonPath("$.requests[1].content.parts[0].text").value("Sách SQL"))
                .andExpect(jsonPath("$.requests[0].taskType").value("RETRIEVAL_DOCUMENT"))
                .andExpect(jsonPath("$.requests[0].outputDimensionality").value(768))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
        server.expect(anything())
                .andExpect(jsonPath("$.requests[0].taskType").value("RETRIEVAL_QUERY"))
                .andExpect(jsonPath("$.requests[0].content.parts[0].text").value("Học lập trình"))
                .andRespond(withSuccess(new ObjectMapper().writeValueAsString(Map.of("embeddings",
                        List.of(Map.of("values", vector)))), MediaType.APPLICATION_JSON));
        var result = model.call(new EmbeddingRequest(List.of("Sách Java", "Sách SQL"), null));
        assertEquals(2, result.getResults().size());
        assertEquals(0.6f, result.getResult().getOutput()[0], 0.00001f);
        assertEquals(0.8f, model.embed("Học lập trình")[1], 0.00001f);
        assertEquals("Nội dung thật", model.getEmbeddingContent(new Document("Nội dung thật")));
        server.verify();
    }

    @Test
    void rejectsWrongNumberOrDimensionsOfProviderVectors() {
        var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        var model = new GeminiEmbeddingModel(builder.build(),new com.bookstore.ai.AiStatusService());
        server.expect(anything()).andRespond(withSuccess("{\"embeddings\":[]}", MediaType.APPLICATION_JSON));
        server.expect(anything()).andRespond(withSuccess("{\"embeddings\":[{\"values\":[1]}]}", MediaType.APPLICATION_JSON));
        assertThrows(IllegalStateException.class, () -> model.embed("query"));
        assertThrows(IllegalStateException.class, () -> model.embed(new Document("book")));
        server.verify();
    }
}
