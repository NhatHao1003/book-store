package com.bookstore.search;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.Semaphore;

@Component
public class EmbeddingGateway {
    private static final Logger log = LoggerFactory.getLogger(EmbeddingGateway.class);
    private final EmbeddingModel model;
    private final SemanticSearchProperties properties;
    private final boolean hasKey;
    private final Semaphore calls = new Semaphore(2);
    private final Clock clock = Clock.systemUTC();
    private long windowStart;
    private int requests;
    private volatile long blockedUntil;

    public EmbeddingGateway(EmbeddingModel model, SemanticSearchProperties properties,
            @Value("${spring.ai.google.genai.embedding.api-key:${GEMINI_API_KEY:}}") String apiKey) {
        this.model = model;
        this.properties = properties;
        this.hasKey = apiKey != null && !apiKey.isBlank();
    }

    public String configurationStatus() {
        if (!properties.enabled())
            return "DISABLED";
        return hasKey ? "READY" : "MISSING_KEY";
    }

    public List<float[]> embed(List<String> texts, String task) {
        if (!"READY".equals(configurationStatus()) || clock.millis() < blockedUntil || !calls.tryAcquire())
            throw new Unavailable();
        try {
            reserveRequest();
            return model.call(new EmbeddingRequest(texts, new GeminiEmbeddingOptions(task)))
                    .getResults().stream().map(result -> result.getOutput()).toList();
        } catch (Unavailable e) {
            throw e;
        } catch (RuntimeException e) {
            blockedUntil = clock.millis() + properties.cooldownSeconds() * 1000L;
            // Never log provider response bodies, credentials or the search text.
            log.warn("Gemini embedding unavailable; using keyword search ({})", e.getClass().getSimpleName());
            throw new Unavailable();
        } finally {
            calls.release();
        }
    }

    private synchronized void reserveRequest() {
        long now = clock.millis();
        if (now - windowStart >= 60000) {
            windowStart = now;
            requests = 0;
        }
        if (requests >= properties.requestsPerMinute())
            throw new Unavailable();
        requests++;
    }

    public static final class Unavailable extends RuntimeException {
        public Unavailable() {
            super("Semantic search is temporarily unavailable");
        }
    }
}
