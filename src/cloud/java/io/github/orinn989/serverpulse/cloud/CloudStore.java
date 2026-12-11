package io.github.orinn989.serverpulse.cloud;

import io.github.orinn989.serverpulse.protocol.Telemetry;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Properties;

final class CloudStore {
    enum Role { ADMIN, VIEWER, INGEST }
    record Principal(String keyId, String tenant, String server, Role role) {}
    record ServerInfo(String id, String label) {}
    record IncidentView(String id, String signal, long openedAt, Double openValue, Long closedAt, Double closeValue) {}
    record AuditView(String actor, String action, String target, String time) {}
    record Issued(String keyId, String token) {}
    private final String url;
    private final Properties properties = new Properties();
    private final SecureRandom random = new SecureRandom();

    CloudStore(String url, String user, String password) {
        if (!url.startsWith("jdbc:postgresql://")) throw new IllegalArgumentException("Expected PostgreSQL JDBC URL");
        this.url = url;
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "4");
        properties.setProperty("socketTimeout", "15");
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(url, properties);
    }

    void initialize() throws SQLException {
        try (var connection = open(); var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS sp_servers (
                        tenant text NOT NULL, server_id text NOT NULL, label text NOT NULL,
                        PRIMARY KEY (tenant, server_id)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS sp_keys (
                        key_id text PRIMARY KEY, token_hash bytea UNIQUE NOT NULL, tenant text NOT NULL,
                        server_id text, role text NOT NULL CHECK (role IN ('ADMIN', 'VIEWER', 'INGEST')),
                        expires_at timestamptz NOT NULL, revoked_at timestamptz,
                        CHECK ((role = 'INGEST') = (server_id IS NOT NULL)),
                        FOREIGN KEY (tenant, server_id) REFERENCES sp_servers(tenant, server_id)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS sp_samples (
                        tenant text NOT NULL, server_id text NOT NULL, id text NOT NULL, captured_at bigint NOT NULL,
                        tps double precision, mspt double precision, players int NOT NULL, heap double precision,
                        cpu double precision, PRIMARY KEY (tenant, server_id, id),
                        FOREIGN KEY (tenant, server_id) REFERENCES sp_servers(tenant, server_id)
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS sp_samples_time ON sp_samples(tenant, server_id, captured_at DESC)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS sp_incidents (
                        tenant text NOT NULL, server_id text NOT NULL, id text NOT NULL, signal text NOT NULL,
                        opened_at bigint, open_value double precision, closed_at bigint, close_value double precision,
                        PRIMARY KEY (tenant, server_id, id),
                        FOREIGN KEY (tenant, server_id) REFERENCES sp_servers(tenant, server_id)
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS sp_incidents_time ON sp_incidents(tenant, server_id, opened_at DESC)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS sp_audit (
                        id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                        tenant text NOT NULL, actor text NOT NULL, action text NOT NULL,
                        target text NOT NULL, happened_at timestamptz NOT NULL DEFAULT now()
                    )
                    """);
            connection.commit();
        }
    }

    Principal authenticate(String token) throws SQLException {
        try (var db = open(); var query = db.prepareStatement("""
                SELECT key_id, tenant, server_id, role FROM sp_keys
                WHERE token_hash = ? AND revoked_at IS NULL AND expires_at > now()
                """)) {
            query.setBytes(1, hash(token));
            try (var row = query.executeQuery()) {
                return row.next() ? new Principal(row.getString(1), row.getString(2), row.getString(3),
                        Role.valueOf(row.getString(4))) : null;
            }
        }
    }

    Issued operator(String tenant, Role role) throws SQLException {
        if (!Telemetry.slug(tenant) || role == Role.INGEST) throw new IllegalArgumentException("Invalid operator scope");
        try (var db = open()) {
            db.setAutoCommit(false);
            var key = issue(db, tenant, null, role);
            audit(db, tenant, "local-cli", "issue_" + role.name(), key.keyId());
            db.commit();
            return key;
        }
    }

    boolean revokeOperator(String tenant, String keyId) throws SQLException {
        if (!Telemetry.slug(tenant) || !Telemetry.eventId(keyId)) throw new IllegalArgumentException("Invalid operator scope");
        try (var db = open(); var query = db.prepareStatement("""
                UPDATE sp_keys SET revoked_at=now() WHERE tenant=? AND key_id=? AND server_id IS NULL AND revoked_at IS NULL
                """)) {
            db.setAutoCommit(false);
            query.setString(1, tenant);
            query.setString(2, keyId);
            if (query.executeUpdate() == 0) return false;
            audit(db, tenant, "local-cli", "revoke_operator", keyId);
            db.commit();
            return true;
        }
    }

    Issued enroll(Principal admin, String server, String label) throws SQLException {
        try (var db = open(); var query = db.prepareStatement("INSERT INTO sp_servers VALUES (?, ?, ?) ON CONFLICT DO NOTHING")) {
            db.setAutoCommit(false);
            pair(query, admin, server);
            query.setString(3, label);
            if (query.executeUpdate() != 1) return null;
            var key = issue(db, admin.tenant(), server, Role.INGEST);
            audit(db, admin.tenant(), admin.keyId(), "enroll", server);
            db.commit();
            return key;
        }
    }

    Issued rotate(Principal admin, String server, boolean issueNew) throws SQLException {
        try (var db = open()) {
            db.setAutoCommit(false);
            try (var query = db.prepareStatement("SELECT 1 FROM sp_servers WHERE tenant=? AND server_id=? FOR NO KEY UPDATE")) {
                pair(query, admin, server);
                try (var row = query.executeQuery()) { if (!row.next()) return null; }
            }
            try (var query = db.prepareStatement("UPDATE sp_keys SET revoked_at=now() WHERE tenant=? AND server_id=? AND revoked_at IS NULL")) {
                pair(query, admin, server);
                query.executeUpdate();
            }
            audit(db, admin.tenant(), admin.keyId(), issueNew ? "rotate" : "revoke", server);
            var key = issueNew ? issue(db, admin.tenant(), server, Role.INGEST) : new Issued("", "");
            db.commit();
            return key;
        }
    }

    private Issued issue(Connection db, String tenant, String server, Role role) throws SQLException {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String keyId = java.util.UUID.randomUUID().toString();
        try (var query = db.prepareStatement("""
                INSERT INTO sp_keys (key_id, token_hash, tenant, server_id, role, expires_at)
                VALUES (?, ?, ?, ?, ?, now() + interval '90 days')
                """)) {
            query.setString(1, keyId);
            query.setBytes(2, hash(token));
            query.setString(3, tenant);
            query.setString(4, server);
            query.setString(5, role.name());
            query.executeUpdate();
        }
        return new Issued(keyId, token);
    }

    private static void audit(Connection db, String tenant, String actor, String action, String target) throws SQLException {
        try (var query = db.prepareStatement("INSERT INTO sp_audit (tenant, actor, action, target) VALUES (?, ?, ?, ?)")) {
            query.setString(1, tenant);
            query.setString(2, actor);
            query.setString(3, action);
            query.setString(4, target);
            query.executeUpdate();
        }
    }

    List<ServerInfo> servers(Principal user) throws SQLException {
        try (var db = open(); var query = db.prepareStatement(
                "SELECT server_id, label FROM sp_servers WHERE tenant=? ORDER BY server_id LIMIT 500")) {
            query.setString(1, user.tenant());
            var servers = new ArrayList<ServerInfo>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) servers.add(new ServerInfo(rows.getString(1), rows.getString(2)));
            }
            return servers;
        }
    }

    List<Telemetry.Sample> samples(Principal user, String server, long before, String beforeId) throws SQLException {
        try (var db = open(); var query = db.prepareStatement("""
                SELECT id, captured_at, tps, mspt, players, heap, cpu FROM sp_samples
                WHERE tenant=? AND server_id=? AND (captured_at, id) < (?, ?)
                ORDER BY captured_at DESC, id DESC LIMIT 300
                """)) {
            pair(query, user, server);
            query.setLong(3, before);
            query.setString(4, beforeId);
            var samples = new ArrayList<Telemetry.Sample>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) samples.add(new Telemetry.Sample(rows.getString(1), rows.getLong(2),
                        (Double) rows.getObject(3), (Double) rows.getObject(4), rows.getInt(5),
                        (Double) rows.getObject(6), (Double) rows.getObject(7)));
            }
            return samples;
        }
    }

    List<AuditView> audit(Principal admin) throws SQLException {
        try (var db = open(); var query = db.prepareStatement("""
                SELECT actor, action, target, happened_at FROM sp_audit WHERE tenant=? ORDER BY id DESC LIMIT 100
                """)) {
            query.setString(1, admin.tenant());
            var audit = new ArrayList<AuditView>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) audit.add(new AuditView(rows.getString(1), rows.getString(2),
                        rows.getString(3), rows.getObject(4, java.time.OffsetDateTime.class).toInstant().toString()));
            }
            return audit;
        }
    }

    List<IncidentView> incidents(Principal user, String server) throws SQLException {
        try (var db = open(); var query = db.prepareStatement("""
                SELECT id, signal, opened_at, open_value, closed_at, close_value FROM sp_incidents
                WHERE tenant=? AND server_id=? AND opened_at IS NOT NULL ORDER BY opened_at DESC LIMIT 100
                """)) {
            pair(query, user, server);
            var incidents = new ArrayList<IncidentView>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) incidents.add(new IncidentView(rows.getString(1), rows.getString(2),
                        rows.getLong(3), (Double) rows.getObject(4), (Long) rows.getObject(5), (Double) rows.getObject(6)));
            }
            return incidents;
        }
    }

    void ingest(Principal machine, Telemetry batch) throws SQLException {
        try (var db = open(); var samples = db.prepareStatement("""
                INSERT INTO sp_samples VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """); var events = db.prepareStatement("""
                INSERT INTO sp_incidents VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant, server_id, id) DO UPDATE SET
                    opened_at = COALESCE(sp_incidents.opened_at, EXCLUDED.opened_at),
                    open_value = COALESCE(sp_incidents.open_value, EXCLUDED.open_value),
                    closed_at = COALESCE(sp_incidents.closed_at, EXCLUDED.closed_at),
                    close_value = COALESCE(sp_incidents.close_value, EXCLUDED.close_value)
                WHERE sp_incidents.signal = EXCLUDED.signal
                """)) {
            db.setAutoCommit(false);
            try (var verify = db.prepareStatement("""
                    SELECT 1 FROM sp_keys WHERE key_id=? AND tenant=? AND server_id=?
                        AND revoked_at IS NULL AND expires_at > now() FOR SHARE
                    """)) {
                verify.setString(1, machine.keyId());
                verify.setString(2, machine.tenant());
                verify.setString(3, machine.server());
                try (var row = verify.executeQuery()) {
                    if (!row.next()) throw new SQLException("Credential revoked before ingest", "28000");
                }
            }
            for (var event : batch.events()) {
                if (event.sample() != null) {
                    var s = event.sample();
                    pair(samples, machine, machine.server());
                    samples.setString(3, s.id());
                    samples.setLong(4, s.capturedAt());
                    samples.setObject(5, s.tps(), Types.DOUBLE);
                    samples.setObject(6, s.mspt(), Types.DOUBLE);
                    samples.setInt(7, s.players());
                    samples.setObject(8, s.heapPercent(), Types.DOUBLE);
                    samples.setObject(9, s.cpuPercent(), Types.DOUBLE);
                    samples.addBatch();
                } else {
                    var i = event.incident();
                    pair(events, machine, machine.server());
                    events.setString(3, i.id());
                    events.setString(4, i.signal());
                    events.setObject(5, i.opened() ? i.time() : null, Types.BIGINT);
                    events.setObject(6, i.opened() ? i.value() : null, Types.DOUBLE);
                    events.setObject(7, i.opened() ? null : i.time(), Types.BIGINT);
                    events.setObject(8, i.opened() ? null : i.value(), Types.DOUBLE);
                    events.addBatch();
                }
            }
            samples.executeBatch();
            events.executeBatch();
            db.commit();
        }
    }

    private static void pair(PreparedStatement query, Principal principal, String server) throws SQLException {
        query.setString(1, principal.tenant());
        query.setString(2, server);
    }

    private static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
