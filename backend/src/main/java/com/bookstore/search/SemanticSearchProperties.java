package com.bookstore.search;

import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;

@Validated
@ConfigurationProperties("app.search.semantic")
public record SemanticSearchProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("gemini-embedding-001") @Pattern(regexp = "[a-zA-Z0-9._-]+") String model,
        @DefaultValue("768") @Min(128) @Max(3072) int dimensions,
        @DefaultValue("./.search-index/books.json") Path indexFile,
        @DefaultValue("0.55") @DecimalMin("0.0") @DecimalMax("1.0") double minSimilarity,
        @DefaultValue("5000") @Min(1) @Max(5000) int maxBooks,
        @DefaultValue("60000") @Min(1000) long refreshMs,
        @DefaultValue("300") @Min(1) int queryCacheSeconds,
        @DefaultValue("60") @Min(1) int requestsPerMinute,
        @DefaultValue("60") @Min(1) int cooldownSeconds) {

    public String signature() {
        return model + ":" + dimensions + ":RETRIEVAL_DOCUMENT:v1";
    }
}
