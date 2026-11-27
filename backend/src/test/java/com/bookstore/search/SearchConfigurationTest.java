package com.bookstore.search;

import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SearchConfigurationTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(SearchConfiguration.class)
            .withBean(com.bookstore.ai.AiStatusService.class)
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class));

    @Test
    void queryAndDocumentHaveIndependentTransportTimeouts() {
        context.withPropertyValues("app.search.semantic.enabled=true", "app.search.semantic.api-key=local-test-key")
                .run(app -> {
                    var model = app.getBean(EmbeddingModel.class);
                    var query = org.springframework.test.util.ReflectionTestUtils.getField(model, "queryClient");
                    var document = org.springframework.test.util.ReflectionTestUtils.getField(model, "client");
                    var queryFactory = org.springframework.test.util.ReflectionTestUtils.getField(query, "clientRequestFactory");
                    var documentFactory = org.springframework.test.util.ReflectionTestUtils.getField(document, "clientRequestFactory");
                    assertThat(org.springframework.test.util.ReflectionTestUtils.getField(queryFactory, "readTimeout"))
                            .isEqualTo(java.time.Duration.ofSeconds(3));
                    assertThat(org.springframework.test.util.ReflectionTestUtils.getField(documentFactory, "readTimeout"))
                            .isEqualTo(java.time.Duration.ofSeconds(15));
                });
    }
    @Test
    void disabledDoesNotRequireKeyModelOrVectorTable() {
        context.withPropertyValues("app.search.semantic.enabled=false", "GEMINI_API_KEY=")
                .run(app -> {
                    assertThat(app).hasNotFailed();
                    assertThat(app.getBeanProvider(EmbeddingModel.class).getIfAvailable()).isNull();
                    assertThat(app.getBeanProvider(VectorStore.class).getIfAvailable()).isNull();
                    verify(app.getBean(JdbcTemplate.class)).afterPropertiesSet();
                    verifyNoMoreInteractions(app.getBean(JdbcTemplate.class));
                });
    }

    @Test
    void acceptsKeyFromApplicationPropertiesWithoutCallingProviderOrDatabase() {
        context.withPropertyValues("app.search.semantic.enabled=true", "app.search.semantic.api-key=local-test-key")
                .run(app -> {
                    assertThat(app).hasNotFailed();
                    assertThat(app.getBeanProvider(EmbeddingModel.class).getIfAvailable())
                            .isInstanceOf(GeminiEmbeddingModel.class);
                    assertThat(app.getBeanProvider(VectorStore.class).getIfAvailable()).isNotNull();
                    verify(app.getBean(JdbcTemplate.class)).afterPropertiesSet();
                    verifyNoMoreInteractions(app.getBean(JdbcTemplate.class));
                });
    }

    @Test
    void enabledWithoutKeyStillStartsWithoutVectorTable() {
        context.withPropertyValues("app.search.semantic.enabled=true", "GEMINI_API_KEY=")
                .run(app -> {
                    assertThat(app).hasNotFailed();
                    assertThat(app.getBeanProvider(EmbeddingModel.class).getIfAvailable()).isNull();
                    assertThat(app.getBeanProvider(VectorStore.class).getIfAvailable()).isNull();
                    verify(app.getBean(JdbcTemplate.class)).afterPropertiesSet();
                    verifyNoMoreInteractions(app.getBean(JdbcTemplate.class));
                });
    }
}
