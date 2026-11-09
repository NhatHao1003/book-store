package com.bookstore.search;

import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.search.semantic")
public record SemanticSearchProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("http://localhost:11434") @NotBlank String baseUrl,
        @DefaultValue("embeddinggemma") @Pattern(regexp = "embeddinggemma(?::[a-zA-Z0-9._-]+)?") String model,
        @DefaultValue("85462619ee721b466c5927d109d4cb765861907d5417b9109caebc4e614679f1")
        @NotBlank String modelRevision,
        @DefaultValue("768") @Min(768) @Max(768) int dimensions,
        @DefaultValue("0.35") @DecimalMin("0.0") @DecimalMax("1.0") double minSimilarity,
        @DefaultValue("5000") @Min(1) @Max(5000) int maxBooks,
        @DefaultValue("60000") @Min(1000) long refreshMs,
        @DefaultValue("15") @Min(1) @Max(120) int timeoutSeconds,
        @DefaultValue("10") @Min(0) @Max(300) int cooldownSeconds) {

    public String signature() {
        return model + ":" + modelRevision + ":" + dimensions + ":retrieval-prefix-v1";
    }
}
