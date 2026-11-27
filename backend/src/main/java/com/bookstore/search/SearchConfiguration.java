package com.bookstore.search;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.mariadb.MariaDBVectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(SearchConfiguration.Properties.class)
public class SearchConfiguration {
    // Bảng riêng, không đọc nhầm vector EmbeddingGemma dù cùng 768 chiều.
    public static final String VECTOR_TABLE = "book_search_vectors_gemini";

    @Bean
    ThreadPoolTaskExecutor bookVectorExecutor() {
        var executor=new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("book-vector-");
        return executor;
    }

    @Bean
    @ConditionalOnProperty(name = "app.search.semantic.enabled", havingValue = "true")
    EmbeddingModel embeddingModel(Properties properties,com.bookstore.ai.AiStatusService status,
            @Value("${app.search.semantic.api-key:}") String apiKey) {
        if (apiKey.isBlank()) {
            return null;
        }
        var document = embeddingClient(apiKey, Duration.ofSeconds(properties.timeoutSeconds()));
        var query = embeddingClient(apiKey, Duration.ofSeconds(3));
        return new GeminiEmbeddingModel(query, document, status, java.time.Clock.systemUTC());
    }

    private RestClient embeddingClient(String apiKey, Duration timeout) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        return RestClient.builder().baseUrl("https://generativelanguage.googleapis.com")
                .defaultHeader("x-goog-api-key", apiKey).requestFactory(factory).build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.search.semantic.enabled", havingValue = "true")
    VectorStore vectorStore(JdbcTemplate jdbc, ObjectProvider<EmbeddingModel> models) {
        var model = models.getIfAvailable();
        if (model == null) {
            return null;
        }
        return MariaDBVectorStore.builder(jdbc, model)
                .vectorTableName(VECTOR_TABLE).dimensions(768)
                .distanceType(MariaDBVectorStore.MariaDBDistanceType.COSINE)
                .initializeSchema(false).schemaValidation(false).build();
    }
    @ConfigurationProperties("app.search.semantic")
    public record Properties(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("0.45") double minSimilarity,
            @DefaultValue("15") int timeoutSeconds) {
        public Properties {
            if (minSimilarity < 0 || minSimilarity > 1 || !Double.isFinite(minSimilarity)
                    || timeoutSeconds < 1 || timeoutSeconds > 120) {
                throw new IllegalArgumentException("Cấu hình tìm kiếm ngữ nghĩa không hợp lệ.");
            }
        }
    }
}
