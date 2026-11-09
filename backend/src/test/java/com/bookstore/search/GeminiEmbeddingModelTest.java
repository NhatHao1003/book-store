package com.bookstore.search;

import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GeminiEmbeddingModelTest {
    @Test
    void sendsQueryTaskDimensionsAndKeyHeaderAndReadsEmbedding() {
        var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com")
                .defaultHeader("x-goog-api-key", "fixture-key");
        var server = MockRestServiceServer.bindTo(builder).build();
        var model = new GeminiEmbeddingModel(builder.build(), "gemini-embedding-001", 2);
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-embedding-001:batchEmbedContents"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "fixture-key"))
                .andExpect(jsonPath("$.requests[0].taskType").value("RETRIEVAL_QUERY"))
                .andExpect(jsonPath("$.requests[0].outputDimensionality").value(2))
                .andExpect(jsonPath("$.requests[0].content.parts[0].text").value("bớt trì hoãn"))
                .andRespond(withSuccess("{\"embeddings\":[{\"values\":[1,0]}]}", MediaType.APPLICATION_JSON));

        var result = model.call(new EmbeddingRequest(List.of("bớt trì hoãn"),
                new GeminiEmbeddingOptions("RETRIEVAL_QUERY")));
        assertArrayEquals(new float[]{1, 0}, result.getResult().getOutput());
        server.verify();
    }

    @Test
    void sendsDocumentTaskAndRejectsMalformedVectors() {
        var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        var model = new GeminiEmbeddingModel(builder.build(), "gemini-embedding-001", 2);
        server.expect(anything())
                .andExpect(jsonPath("$.requests[0].taskType").value("RETRIEVAL_DOCUMENT"))
                .andRespond(withSuccess("{\"embeddings\":[{\"values\":[0,0]}]}", MediaType.APPLICATION_JSON));
        assertThrows(IllegalStateException.class, () -> model.embed("Nội dung sách"));
        server.verify();
    }
}
