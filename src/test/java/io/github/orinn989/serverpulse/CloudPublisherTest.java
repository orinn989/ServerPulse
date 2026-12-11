package io.github.orinn989.serverpulse;

import com.sun.net.httpserver.HttpServer;
import io.github.orinn989.serverpulse.protocol.Telemetry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CloudPublisherTest {
    @TempDir Path directory;

    @Test
    void keepsUnacknowledgedBatchAndReplaysItAfterPublisherRestart() throws Exception {
        String id = UUID.randomUUID().toString() + "-1";
        try (var database = new HistoryDatabase(directory.resolve("history.sqlite"))) {
            database.begin();
            database.enqueue(new Telemetry.Entry(new Telemetry.Sample(id, 1000, 20.0, 12.0, 2, 50.0, null), null));
            database.commit();
        }
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 4);
        var first = new CountDownLatch(1);
        var replay = new CountDownLatch(1);
        var acknowledge = new AtomicBoolean();
        var original = new AtomicReference<String>();
        var retried = new AtomicReference<String>();
        server.createContext("/v1/servers/synthetic/ingest", exchange -> {
            try (exchange) {
                var raw = new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                if (!acknowledge.get()) {
                    original.set(raw);
                    exchange.sendResponseHeaders(503, -1);
                    first.countDown();
                } else {
                    retried.set(raw);
                    exchange.sendResponseHeaders(200, -1);
                    replay.countDown();
                }
            }
        });
        server.start();
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
        try {
            try (var publisher = new CloudPublisher(directory, endpoint, "synthetic", "a".repeat(43))) {
                publisher.start();
                assertTrue(first.await(8, TimeUnit.SECONDS));
                assertEquals(1, pending());
            }
            acknowledge.set(true);
            try (var publisher = new CloudPublisher(directory, endpoint, "synthetic", "a".repeat(43))) {
                publisher.start();
                assertTrue(replay.await(8, TimeUnit.SECONDS));
                long expires = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
                while (pending() > 0 && System.nanoTime() < expires) Thread.sleep(20);
                assertEquals(0, pending());
                assertEquals(original.get(), retried.get());
                assertTrue(retried.get().contains(id));
            }
        } finally {
            server.stop(0);
        }
    }

    private int pending() throws Exception {
        try (var connection = new HistoryReports(directory).readOnly();
             var query = connection.createStatement();
             var rows = query.executeQuery("SELECT count(*) FROM cloud_outbox")) {
            return rows.getInt(1);
        }
    }
}
