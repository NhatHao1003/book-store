package com.bookstore.search;

import com.bookstore.ai.AiStatusService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import static org.junit.jupiter.api.Assertions.*;

class QueryEmbeddingTimeoutTest {
    @Test
    void realJdkTransportStopsWaitingAfterQueryTimeout() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var release = new CountDownLatch(1);
        var executor = Executors.newSingleThreadExecutor();
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            try { release.await(); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            finally { exchange.close(); }
        });
        server.start();
        try {
            var configured = new SearchConfiguration().embeddingModel(new SearchConfiguration.Properties(true, .45, 15),
                    new AiStatusService(), "local-test-key");
            var query = ReflectionTestUtils.getField(configured, "queryClient");
            var factory = (JdkClientHttpRequestFactory) ReflectionTestUtils.getField(query, "clientRequestFactory");
            var local = RestClient.builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                    .requestFactory(factory).build();
            var model = new GeminiEmbeddingModel(local, local, new AiStatusService(), Clock.systemUTC());
            long started = System.nanoTime();
            assertThrows(ResourceAccessException.class, () -> model.embed("query"));
            long elapsed = Duration.ofNanos(System.nanoTime() - started).toMillis();
            assertTrue(elapsed >= 2500 && elapsed < 6000, "HTTP query timeout elapsed " + elapsed + "ms");
        } finally {
            release.countDown();
            server.stop(0);
            executor.shutdownNow();
        }
    }
}
