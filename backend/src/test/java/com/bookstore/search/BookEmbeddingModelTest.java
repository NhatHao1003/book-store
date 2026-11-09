package com.bookstore.search;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.*;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class BookEmbeddingModelTest {
    @Test
    void formatsDocumentsAndQueriesDifferentlyWithoutDoublePrefixes() {
        var received = new AtomicReference<EmbeddingRequest>();
        var model = new BookEmbeddingModel(new EmbeddingModel() {
            public float[] embed(Document document) {
                throw new UnsupportedOperationException();
            }

            public EmbeddingResponse call(EmbeddingRequest request) {
                received.set(request);
                float[] vector = new float[768];
                vector[0] = 1;
                return new EmbeddingResponse(List.of(new Embedding(vector, 0)));
            }
        }, BookSearchIndexTest.properties());
        model.embed("học Java");
        assertEquals("task: search result | query: học Java", received.get().getInstructions().getFirst());
        var document = new Document("Nội dung", Map.of("title", "Java"));
        model.embed(List.of(document), EmbeddingOptions.builder().build(), documents -> List.of(documents));
        assertEquals("title: Java | text: Nội dung", received.get().getInstructions().getFirst());
        assertEquals(768, model.dimensions());
    }

    @Test
    void rejectsInvalidVectors() {
        for (float[] invalid : List.of(new float[1], new float[768], invalidNumberVector())) {
            EmbeddingModel provider = org.mockito.Mockito.mock(EmbeddingModel.class);
            org.mockito.Mockito.when(provider.call(org.mockito.ArgumentMatchers.any()))
                    .thenReturn(new EmbeddingResponse(List.of(new Embedding(invalid, 0))));
            var model = new BookEmbeddingModel(provider, BookSearchIndexTest.properties());
            assertThrows(IllegalStateException.class, () -> model.embed("query"));
        }
    }

    private float[] invalidNumberVector() {
        float[] vector = new float[768];
        vector[0] = Float.NaN;
        return vector;
    }

    @Test
    void disabledConfigurationNeedsNeitherModelNorVectorTable() {
        new ApplicationContextRunner().withUserConfiguration(SearchConfiguration.class)
                .withPropertyValues("app.search.semantic.enabled=false")
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    assertTrue(context.getBeansOfType(EmbeddingModel.class).isEmpty());
                    assertTrue(context.getBeansOfType(VectorStore.class).isEmpty());
                });
    }

    @Test
    void missingOllamaModelDoesNotLeakProviderResponseAndCooldownAvoidsRepeatedRequests() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://localhost:11434/api/embed"))
                .andExpect(jsonPath("$.input[0]").value("task: search result | query: Java"))
                .andRespond(withStatus(org.springframework.http.HttpStatus.NOT_FOUND)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"fixture-private-provider-response\"}"));
        var ollama = OllamaEmbeddingModel.builder()
                .ollamaApi(OllamaApi.builder().baseUrl("http://localhost:11434").restClientBuilder(builder).build())
                .defaultOptions(OllamaEmbeddingOptions.builder().model("embeddinggemma").build()).build();
        var settings = BookSearchIndexTest.properties();
        var cooldown = new SemanticSearchProperties(true, settings.baseUrl(), settings.model(), settings.modelRevision(),
                768, settings.minSimilarity(), 5000, 60000, 15, 10);
        var model = new BookEmbeddingModel(ollama, cooldown);
        var error = assertThrows(IllegalStateException.class, () -> model.embed("Java"));
        assertFalse(error.getMessage().contains("fixture-private"));
        assertThrows(IllegalStateException.class, () -> model.embed("Java"));
        server.verify();
    }
}
