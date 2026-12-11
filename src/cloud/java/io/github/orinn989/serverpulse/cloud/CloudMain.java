package io.github.orinn989.serverpulse.cloud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.orinn989.serverpulse.protocol.Telemetry;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class CloudMain {
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final int MAX_BODY = 128 * 1024;
    private final CloudStore store;
    private record Enrollment(String id, String label) {}

    private CloudMain(CloudStore store) {
        this.store = store;
    }

    public static void main(String[] args) {
        try {
            var store = new CloudStore(required("SP_CLOUD_JDBC"), required("SP_CLOUD_DB_USER"), required("SP_CLOUD_DB_PASSWORD"));
            if (args.length == 3 && args[0].equals("issue-operator")) {
                store.initialize();
                var role = CloudStore.Role.valueOf(args[2].toUpperCase(Locale.ROOT));
                System.out.println(JSON.toJson(store.operator(args[1], role)));
            } else if (args.length == 3 && args[0].equals("revoke-operator")) {
                store.initialize();
                System.out.println(JSON.toJson(Map.of("revoked", store.revokeOperator(args[1], args[2]))));
            } else if (args.length == 0 || (args.length == 1 && args[0].equals("serve"))) {
                store.initialize();
                int port = Integer.parseInt(System.getenv().getOrDefault("SP_CLOUD_PORT", "8080"));
                if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid cloud port");
                new CloudMain(store).serve(new InetSocketAddress(System.getenv().getOrDefault("SP_CLOUD_BIND", "127.0.0.1"), port));
            } else {
                System.err.println("Usage: java -jar serverpulse-cloud.jar [serve | issue-operator <tenant> <admin|viewer>"
                        + " | revoke-operator <tenant> <key-id>]");
                System.exit(2);
            }
        } catch (IOException | SQLException | IllegalArgumentException failure) {
            // JDBC errors may contain credentials or endpoints.
            System.err.println("Cloud startup failed. Check database connectivity, configuration and arguments.");
            System.exit(1);
        }
    }

    private void serve(InetSocketAddress address) throws IOException {
        var server = HttpServer.create(address, 64);
        var pool = new ThreadPoolExecutor(6, 6, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64),
                Thread.ofPlatform().name("serverpulse-cloud-", 0).factory());
        server.setExecutor(pool);
        server.createContext("/", this::handle);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(2);
            pool.shutdownNow();
        }));
        server.start();
        System.out.println("ServerPulse Cloud listening on " + address);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            var headers = exchange.getResponseHeaders();
            headers.set("Cache-Control", "no-store");
            headers.set("X-Content-Type-Options", "nosniff");
            headers.set("Referrer-Policy", "no-referrer");
            headers.set("Content-Security-Policy", "default-src 'none'; connect-src 'self'; script-src 'self'; "
                    + "style-src 'self'; img-src 'self'; base-uri 'none'; frame-ancestors 'none'; form-action 'none'");
            try {
                route(exchange);
            } catch (InputError failure) {
                reply(exchange, failure.status, Map.of("error", failure.getMessage()));
            } catch (JsonParseException | IllegalArgumentException failure) {
                reply(exchange, 400, Map.of("error", "Invalid request"));
            } catch (SQLException failure) {
                int status = "28000".equals(failure.getSQLState()) ? 403 : 503;
                reply(exchange, status, Map.of("error", status == 403 ? "Credential revoked" : "Storage unavailable"));
            }
        }
    }

    private void route(HttpExchange exchange) throws IOException, SQLException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        if (method.equals("GET") && path.equals("/health")) {
            reply(exchange, 200, Map.of("status", "running"));
            return;
        }
        if (method.equals("GET") && switch (path) {
            case "/" -> asset(exchange, "/dashboard/index.html", "text/html");
            case "/app.js" -> asset(exchange, "/dashboard/app.js", "text/javascript");
            case "/styles.css" -> asset(exchange, "/dashboard/styles.css", "text/css");
            default -> false;
        }) return;
        if (!path.startsWith("/v1/")) throw new InputError(404, "Unknown route");

        String bearer = exchange.getRequestHeaders().getFirst("Authorization");
        if (bearer == null || !bearer.matches("Bearer [A-Za-z0-9_-]{43}")) {
            throw new InputError(401, "Bearer credential required");
        }
        var principal = store.authenticate(bearer.substring(7));
        if (principal == null) throw new InputError(401, "Credential invalid or expired");

        if (path.equals("/v1/audit")) {
            requireMethod(method, "GET");
            admin(principal);
            reply(exchange, 200, store.audit(principal));
            return;
        }

        if (path.equals("/v1/servers")) {
            if (method.equals("GET")) {
                operator(principal);
                reply(exchange, 200, store.servers(principal));
            } else if (method.equals("POST")) {
                admin(principal);
                var request = body(exchange, Enrollment.class);
                if (request == null || !Telemetry.slug(request.id()) || request.label() == null
                        || request.label().isBlank() || request.label().length() > 80
                        || request.label().codePoints().anyMatch(Character::isISOControl)) {
                    throw new InputError(400, "Invalid server ID or label");
                }
                var issued = store.enroll(principal, request.id(), request.label());
                if (issued == null) throw new InputError(409, "Server already enrolled");
                reply(exchange, 201, issued);
            } else throw new InputError(405, "Method not allowed");
            return;
        }

        String[] parts = path.split("/", -1);
        if (parts.length != 5 || !parts[2].equals("servers") || !Telemetry.slug(parts[3])) {
            throw new InputError(404, "Unknown route");
        }
        String server = parts[3];
        switch (parts[4]) {
            case "ingest" -> {
                requireMethod(method, "POST");
                if (principal.role() != CloudStore.Role.INGEST || !server.equals(principal.server())) {
                    throw new InputError(403, "Server credential required");
                }
                var batch = body(exchange, Telemetry.class);
                if (batch == null || !batch.valid(System.currentTimeMillis())) throw new InputError(400, "Invalid telemetry batch");
                store.ingest(principal, batch);
                reply(exchange, 200, Map.of("accepted", batch.events().size()));
            }
            case "samples" -> {
                requireMethod(method, "GET");
                operator(principal);
                String query = exchange.getRequestURI().getRawQuery();
                long before = Long.MAX_VALUE;
                String beforeId = "";
                if (query != null) {
                    String[] cursor = query.split("&", -1);
                    if (cursor.length != 2 || !cursor[0].matches("before=[0-9]{1,19}")
                            || !cursor[1].startsWith("beforeId=")) throw new InputError(400, "Invalid history cursor");
                    before = Long.parseLong(cursor[0].substring(7));
                    beforeId = cursor[1].substring(9);
                    if (!Telemetry.eventId(beforeId)) throw new InputError(400, "Invalid history cursor");
                }
                reply(exchange, 200, store.samples(principal, server, before, beforeId));
            }
            case "incidents" -> {
                requireMethod(method, "GET");
                operator(principal);
                reply(exchange, 200, store.incidents(principal, server));
            }
            case "rotate", "revoke" -> {
                requireMethod(method, "POST");
                admin(principal);
                boolean rotate = parts[4].equals("rotate");
                var issued = store.rotate(principal, server, rotate);
                if (issued == null) throw new InputError(404, "Server not found");
                reply(exchange, 200, rotate ? issued : Map.of("revoked", true));
            }
            default -> throw new InputError(404, "Unknown route");
        }
    }

    private static <T> T body(HttpExchange exchange, Class<T> type) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.split(";", 2)[0].strip().equalsIgnoreCase("application/json")) {
            throw new InputError(415, "Expected JSON");
        }
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
        if (bytes.length > MAX_BODY) throw new InputError(413, "Request too large");
        return JSON.fromJson(new String(bytes, StandardCharsets.UTF_8), type);
    }

    private static void requireMethod(String actual, String expected) {
        if (!actual.equals(expected)) throw new InputError(405, "Method not allowed");
    }

    private static void operator(CloudStore.Principal principal) {
        if (principal.role() == CloudStore.Role.INGEST) throw new InputError(403, "Operator credential required");
    }

    private static void admin(CloudStore.Principal principal) {
        if (principal.role() != CloudStore.Role.ADMIN) throw new InputError(403, "Administrator credential required");
    }

    private static boolean asset(HttpExchange exchange, String file, String type) throws IOException {
        try (var resource = CloudMain.class.getResourceAsStream(file)) {
            if (resource == null) return false;
            send(exchange, 200, resource.readAllBytes(), type);
            return true;
        }
    }

    private static void reply(HttpExchange exchange, int status, Object value) throws IOException {
        send(exchange, status, JSON.toJson(value).getBytes(StandardCharsets.UTF_8), "application/json");
    }

    private static void send(HttpExchange exchange, int status, byte[] value, String contentType) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType + "; charset=utf-8");
        exchange.sendResponseHeaders(status, value.length);
        exchange.getResponseBody().write(value);
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing cloud configuration");
        return value;
    }

    private static final class InputError extends RuntimeException {
        final int status;
        InputError(int status, String message) { super(message); this.status = status; }
    }
}
