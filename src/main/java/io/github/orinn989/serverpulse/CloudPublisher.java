package io.github.orinn989.serverpulse;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.Strictness;
import io.github.orinn989.serverpulse.protocol.Telemetry;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class CloudPublisher implements AutoCloseable {
    static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("ServerPulse-cloud-sync").factory());
    private final HttpClient client;
    private final SQLiteDataSource source;
    private final URI endpoint;
    private final String token;
    private volatile String health = "starting";
    private int failureStreak;
    private volatile boolean closed;

    CloudPublisher(Path directory, String root, String server, String token) {
        this.endpoint = endpoint(root, server);
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("Invalid ServerPulse Cloud token");
        }
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        this.token = token;
        var config = new SQLiteConfig();
        config.setBusyTimeout(500);
        source = new SQLiteDataSource(config);
        source.setUrl("jdbc:sqlite:" + directory.resolve("history.sqlite").toAbsolutePath());
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    }

    static URI endpoint(String root, String server) {
        if (!Telemetry.slug(server) || root == null) throw new IllegalArgumentException("Cloud endpoint and server ID required");
        URI uri;
        try {
            uri = URI.create(root);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Invalid cloud endpoint");
        }
        boolean loopback = "127.0.0.1".equals(uri.getHost()) || "[::1]".equals(uri.getHost());
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || uri.getPort() > 65535 || !(uri.getPath().isEmpty() || uri.getPath().equals("/"))
                || !("https".equals(uri.getScheme()) || loopback && "http".equals(uri.getScheme()))) {
            throw new IllegalArgumentException("Cloud requires HTTPS or a loopback test endpoint");
        }
        return uri.resolve("/v1/servers/" + server + "/ingest");
    }

    void start() { executor.schedule(this::publish, 2, TimeUnit.SECONDS); }

    String health() { return health; }

    private void publish() {
        if (closed) return;
        try {
            sendBatch();
            health = "ready";
            failureStreak = 0;
        } catch (IOException | SQLException | com.google.gson.JsonParseException failure) {
            health = "degraded";
            failureStreak = Math.min(5, failureStreak + 1);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return;
        }
        try {
            if (!closed) executor.schedule(this::publish, failureStreak == 0 ? 5 : 5L << failureStreak, TimeUnit.SECONDS);
        } catch (java.util.concurrent.RejectedExecutionException stopped) {
            // Plugin disable can close the worker between the check and reschedule.
        }
    }

    private void sendBatch() throws IOException, SQLException, InterruptedException {
        var batch = new ArrayList<Telemetry.Entry>();
        long cursor = 0;
        try (var db = source.getConnection(); var query = db.prepareStatement("""
                SELECT seq, payload FROM cloud_outbox ORDER BY seq LIMIT ?
                """)) {
            query.setInt(1, Telemetry.MAX_BATCH);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    cursor = rows.getLong(1);
                    batch.add(JSON.fromJson(rows.getString(2), Telemetry.Entry.class));
                }
            }
        }
        if (batch.isEmpty()) return;
        var payload = new Telemetry(batch);
        if (!payload.valid(System.currentTimeMillis())) throw new IOException("Cloud batch validation failed");
        var request = HttpRequest.newBuilder(endpoint).header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json").timeout(Duration.ofSeconds(8))
                .POST(HttpRequest.BodyPublishers.ofString(JSON.toJson(payload))).build();
        var reply = client.send(request, HttpResponse.BodyHandlers.discarding());
        if (reply.statusCode() != 200) throw new IOException("Cloud ingest not confirmed");
        try (var db = source.getConnection();
             var delete = db.prepareStatement("DELETE FROM cloud_outbox WHERE seq <= ?")) {
            delete.setLong(1, cursor);
            delete.executeUpdate();
        }
    }

    @Override
    public void close() {
        closed = true;
        executor.shutdownNow();
        client.shutdownNow();
    }
}
