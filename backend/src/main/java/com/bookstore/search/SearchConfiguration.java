package com.bookstore.search;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.mariadb.MariaDBVectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(SemanticSearchProperties.class)
public class SearchConfiguration {
    @Bean
    @ConditionalOnProperty(name = "app.search.semantic.enabled", havingValue = "true")
    EmbeddingModel embeddingModel(SemanticSearchProperties properties) {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(properties.timeoutSeconds()));

        // Spring AI gọi API Ollama giúp ta; không cần tự viết request/response HTTP.
        var api = OllamaApi.builder().baseUrl(properties.baseUrl())
                .restClientBuilder(RestClient.builder().requestFactory(factory)).build();
        var ollama = OllamaEmbeddingModel.builder().ollamaApi(api)
                .defaultOptions(OllamaEmbeddingOptions.builder().model(properties.model())
                        .dimensions(properties.dimensions()).keepAlive("30m").truncate(false).build())
                .build();
        // Lớp nhỏ này chỉ thêm prefix đúng cho sách/câu tìm và giới hạn lời gọi.
        return new BookEmbeddingModel(ollama, properties);
    }

    @Bean
    @ConditionalOnProperty(name = "app.search.semantic.enabled", havingValue = "true")
    VectorStore vectorStore(JdbcTemplate jdbc, EmbeddingModel embeddingModel,
                           SemanticSearchProperties properties) {
        // Spring AI tự tạo embedding khi add(), tự truy vấn cosine khi similaritySearch().
        // Bảng do migration tạo; không tạo/xóa schema hoặc gọi Ollama khi khởi động.
        return MariaDBVectorStore.builder(jdbc, embeddingModel)
                .vectorTableName("book_search_vectors").dimensions(properties.dimensions())
                .distanceType(MariaDBVectorStore.MariaDBDistanceType.COSINE)
                .initializeSchema(false).schemaValidation(false).build();
    }
}
