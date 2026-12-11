package io.github.orinn989.serverpulse;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.LongAdder;

final class DiscordAlerts implements AutoCloseable {
    private static final Duration RETRY_LIMIT = Duration.ofMinutes(5);
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final ArrayBlockingQueue<IncidentRules.Change> queue;
    private final LongAdder failed = new LongAdder();
    private final Thread worker;
    private final URI destination;
    private volatile boolean closed;
    private boolean rateLimited;
    private long retryAfterNanos;

    DiscordAlerts(String secret, int capacity) {
        this(webhook(secret), capacity);
    }

    DiscordAlerts(URI destination, int capacity) {
        this.destination = destination;
        queue = new ArrayBlockingQueue<>(capacity);
        worker = Thread.ofPlatform().daemon().name("ServerPulse-discord").start(this::run);
    }

    static URI webhook(String value) {
        if (value == null || !value.matches("https://discord\\.com/api/webhooks/[0-9]{1,24}/[A-Za-z0-9_.-]{20,200}")) {
            throw new IllegalArgumentException("Expected an HTTPS Discord webhook in the configured environment variable");
        }
        return URI.create(value);
    }

    void offer(IncidentRules.Change change) {
        if (!closed && !queue.offer(change)) failed.increment();
    }

    long failed() { return failed.sum(); }

    private void run() {
        try {
            while (!closed) {
                if (!deliver(queue.take())) failed.increment();
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } finally {
            client.shutdownNow();
        }
    }

    private boolean deliver(IncidentRules.Change change) throws InterruptedException {
        String text = String.format(Locale.ROOT, "ServerPulse %s %s (%s, %.1f)",
                change.opened() ? "opened" : "resolved", change.signal(), change.id(), change.value());
        String payload = "{\"allowed_mentions\":{\"parse\":[]},\"content\":\"" + text + "\"}";
        HttpRequest request = HttpRequest.newBuilder(destination).timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload)).build();
        for (int attempt = 1; attempt <= 3; attempt++) {
            if (rateLimited) {
                long remaining = retryAfterNanos - System.nanoTime();
                if (remaining > 0) Thread.sleep(Duration.ofNanos(remaining));
                rateLimited = false;
            }
            try {
                var response = client.send(request, HttpResponse.BodyHandlers.discarding());
                int code = response.statusCode();
                if (code >= 200 && code < 300) return true;
                if (code == 429) {
                    Duration delay = retryAfter(response.headers().firstValue("Retry-After").orElse("2"));
                    // Leave the rate-limit window in force for subsequent queued notifications.
                    retryAfterNanos = System.nanoTime() + delay.toNanos();
                    rateLimited = true;
                    if (delay.compareTo(RETRY_LIMIT) > 0) return false;
                } else if (code < 500) {
                    return false;
                } else if (attempt < 3) {
                    Thread.sleep(Duration.ofSeconds(attempt));
                }
            } catch (IOException failure) {
                if (attempt < 3) Thread.sleep(Duration.ofSeconds(attempt));
            }
        }
        return false;
    }

    private static Duration retryAfter(String value) {
        Duration delay;
        try {
            double seconds = Double.parseDouble(value);
            delay = Double.isFinite(seconds) ? Duration.ofMillis((long) Math.min(seconds * 1000, 86_400_000)) : Duration.ofSeconds(2);
        } catch (NumberFormatException ignored) {
            try {
                delay = Duration.between(ZonedDateTime.now(), ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME));
            } catch (DateTimeParseException invalidDate) {
                delay = Duration.ofSeconds(2);
            }
        }
        return delay.isNegative() ? Duration.ofSeconds(1) : delay.compareTo(Duration.ofDays(1)) > 0 ? Duration.ofDays(1) : delay;
    }

    @Override
    public void close() {
        closed = true;
        worker.interrupt();
    }
}
