package io.github.orinn989.serverpulse;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class DiscordAlertsTest {
    @Test
    void acceptsOnlyTheExpectedDiscordWebhookShapeAndNeverEchoesInvalidInput() {
        var token = "syntheticTestToken000000";
        assertEquals("discord.com", DiscordAlerts.webhook("https://discord.com/api/webhooks/123/" + token).getHost());
        for (var value : new String[] {"http://discord.com/api/webhooks/123/" + token,
                "https://discord.com.evil.example/api/webhooks/123/" + token,
                "https://discord.com/api/webhooks/123/" + token + "?channel=1"}) {
            var failure = assertThrows(IllegalArgumentException.class, () -> DiscordAlerts.webhook(value));
            assertFalse(failure.getMessage().contains(token));
        }
    }

    @Test
    void retriesASyntheticRateLimitAndSuppressesMentions() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 4);
        var posts = new AtomicInteger();
        var accepted = new CountDownLatch(1);
        var payload = new java.util.concurrent.atomic.AtomicReference<String>();
        server.createContext("/", exchange -> {
            try (exchange) {
                payload.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (posts.incrementAndGet() == 1) {
                    exchange.getResponseHeaders().set("Retry-After", "0.05");
                    exchange.sendResponseHeaders(429, -1);
                } else {
                    exchange.sendResponseHeaders(204, -1);
                    accepted.countDown();
                }
            }
        });
        server.start();
        var endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        try (var discord = new DiscordAlerts(endpoint, 2)) {
            discord.offer(new IncidentRules.Change(IncidentRules.Signal.MSPT, "test-event", true, 100, 55));
            assertTrue(accepted.await(8, TimeUnit.SECONDS));
            assertEquals(2, posts.get());
            assertTrue(payload.get().contains("\"allowed_mentions\":{\"parse\":[]}"));
        } finally {
            server.stop(0);
        }
    }
}
