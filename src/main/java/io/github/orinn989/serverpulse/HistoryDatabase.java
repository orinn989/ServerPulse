package io.github.orinn989.serverpulse;

import io.github.orinn989.serverpulse.protocol.Telemetry;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.EnumMap;

final class HistoryDatabase implements AutoCloseable {
    private final Connection connection;

    HistoryDatabase(Path file) throws SQLException {
        SQLiteDataSource source = new SQLiteDataSource();
        source.setUrl("jdbc:sqlite:" + file.toAbsolutePath());
        connection = source.getConnection();
        try {
            initialize();
        } catch (SQLException failure) {
            try {
                connection.close();
            } catch (SQLException closing) {
                failure.addSuppressed(closing);
            }
            throw failure;
        }
    }

    private void initialize() throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout=500");
            statement.execute("PRAGMA journal_mode=WAL");
            int version;
            try (var result = statement.executeQuery("PRAGMA user_version")) {
                version = result.getInt(1);
            }
            if (version == 4) return;
            if (version < 0 || version > 4) throw new SQLException("Unrecognized ServerPulse schema version: " + version);
            begin();
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS samples (
                        id TEXT PRIMARY KEY, captured_at INTEGER NOT NULL, jvm_at INTEGER NOT NULL,
                        tps_1m REAL, tps_5m REAL, tps_15m REAL, mspt REAL, players INTEGER NOT NULL,
                        tick_spikes INTEGER NOT NULL, uptime_ms INTEGER NOT NULL, heap_used INTEGER NOT NULL,
                        heap_max INTEGER, non_heap_used INTEGER NOT NULL, cpu_percent REAL,
                        gc_collections INTEGER, gc_time_ms INTEGER, usable_disk INTEGER
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS samples_time ON samples(captured_at)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS faults (
                        id TEXT PRIMARY KEY, captured_at INTEGER NOT NULL, fingerprint TEXT NOT NULL,
                        owner TEXT NOT NULL, exception_type TEXT NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS faults_time ON faults(captured_at)");
            statement.execute("CREATE INDEX IF NOT EXISTS faults_fingerprint ON faults(fingerprint, captured_at)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS incidents (
                        id TEXT PRIMARY KEY, signal TEXT NOT NULL, opened_at INTEGER NOT NULL,
                        open_value REAL NOT NULL, closed_at INTEGER, close_value REAL
                    )
                    """);
            statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS incidents_open ON incidents(signal) WHERE closed_at IS NULL");
            statement.execute("CREATE INDEX IF NOT EXISTS incidents_closed ON incidents(closed_at)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS network_samples (
                        id TEXT PRIMARY KEY, captured_at INTEGER NOT NULL, sampled_players INTEGER NOT NULL,
                        online_players INTEGER NOT NULL, p50_ms INTEGER, p95_ms INTEGER,
                        prelogin_denied INTEGER NOT NULL, login_denied INTEGER NOT NULL, timed_out INTEGER NOT NULL,
                        kicked INTEGER NOT NULL, other_disconnects INTEGER NOT NULL, sample_age_ms INTEGER
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS network_time ON network_samples(captured_at)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS world_samples (
                        id TEXT PRIMARY KEY, captured_at INTEGER NOT NULL, world TEXT NOT NULL, chunks INTEGER NOT NULL,
                        living INTEGER NOT NULL, mobs INTEGER NOT NULL, items INTEGER NOT NULL, villagers INTEGER NOT NULL,
                        tracking_limited INTEGER NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS world_time ON world_samples(captured_at)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS cloud_outbox (
                        seq INTEGER PRIMARY KEY AUTOINCREMENT, payload TEXT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS spark_evidence (
                        incident_id TEXT PRIMARY KEY, report_url TEXT NOT NULL, added_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("PRAGMA user_version=4");
            commit();
            connection.setAutoCommit(true);
        }
    }

    EnumMap<IncidentRules.Signal, IncidentRules.State> states() throws SQLException {
        var result = new EnumMap<IncidentRules.Signal, IncidentRules.State>(IncidentRules.Signal.class);
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT signal, id FROM incidents WHERE closed_at IS NULL")) {
            while (rows.next()) {
                result.put(IncidentRules.Signal.valueOf(rows.getString(1)), new IncidentRules.State(rows.getString(2), 0));
            }
        }
        return result;
    }

    boolean insert(String id, Observations.Tick tick, Observations.Jvm jvm, long jvmTime) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO samples VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO NOTHING
                """)) {
            statement.setString(1, id);
            statement.setLong(2, tick.time());
            statement.setLong(3, jvmTime);
            setMetric(statement, 4, tick.tps1());
            setMetric(statement, 5, tick.tps5());
            setMetric(statement, 6, tick.tps15());
            setMetric(statement, 7, tick.mspt());
            statement.setInt(8, tick.players());
            statement.setLong(9, tick.peakTickCount());
            statement.setLong(10, jvm.uptimeMs());
            statement.setLong(11, jvm.heapUsed());
            setCounter(statement, 12, jvm.heapMax());
            statement.setLong(13, jvm.nonHeapUsed());
            setMetric(statement, 14, jvm.processCpuPercent());
            setCounter(statement, 15, jvm.gcCollections());
            setCounter(statement, 16, jvm.gcTimeMs());
            setCounter(statement, 17, jvm.usableDisk());
            return statement.executeUpdate() == 1;
        }
    }

    void insert(Observations.Fault fault) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO faults VALUES (?, ?, ?, ?, ?) ON CONFLICT(id) DO NOTHING
                """)) {
            statement.setString(1, fault.id());
            statement.setLong(2, fault.time());
            statement.setString(3, fault.fingerprint());
            statement.setString(4, fault.owner());
            statement.setString(5, fault.exceptionType());
            statement.executeUpdate();
        }
    }

    boolean insert(Observations.Network sample) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO network_samples VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO NOTHING
                """)) {
            statement.setString(1, sample.id());
            statement.setLong(2, sample.time());
            statement.setInt(3, sample.sampledPlayers());
            statement.setInt(4, sample.onlinePlayers());
            setCounter(statement, 5, sample.p50Millis());
            setCounter(statement, 6, sample.p95Millis());
            statement.setLong(7, sample.preLoginDenied());
            statement.setLong(8, sample.loginDenied());
            statement.setLong(9, sample.timedOut());
            statement.setLong(10, sample.kicked());
            statement.setLong(11, sample.otherDisconnects());
            setCounter(statement, 12, sample.sampleAgeMs());
            return statement.executeUpdate() == 1;
        }
    }

    void insert(Observations.WorldTotals sample) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO world_samples VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO NOTHING
                """)) {
            statement.setString(1, sample.id());
            statement.setLong(2, sample.time());
            statement.setString(3, sample.world());
            statement.setLong(4, sample.chunks());
            statement.setLong(5, sample.living());
            statement.setLong(6, sample.mobs());
            statement.setLong(7, sample.items());
            statement.setLong(8, sample.villagers());
            statement.setInt(9, sample.limited() ? 1 : 0);
            statement.executeUpdate();
        }
    }

    void save(IncidentRules.Change change) throws SQLException {
        String sql = change.opened()
                ? "INSERT INTO incidents (opened_at, open_value, id, signal) VALUES (?, ?, ?, ?)"
                : "UPDATE incidents SET closed_at=?, close_value=? WHERE id=? AND signal=? AND closed_at IS NULL";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, change.time());
            statement.setDouble(2, change.value());
            statement.setString(3, change.id());
            statement.setString(4, change.signal().name());
            if (statement.executeUpdate() != 1) throw new SQLException("Incident transition was not applied");
        }
    }

    void prune(long cutoff) throws SQLException {
        prune("DELETE FROM samples WHERE rowid IN (SELECT rowid FROM samples WHERE captured_at < ? LIMIT 500)", cutoff);
        prune("DELETE FROM faults WHERE rowid IN (SELECT rowid FROM faults WHERE captured_at < ? LIMIT 500)", cutoff);
        prune("DELETE FROM network_samples WHERE rowid IN (SELECT rowid FROM network_samples WHERE captured_at < ? LIMIT 500)", cutoff);
        prune("DELETE FROM world_samples WHERE rowid IN (SELECT rowid FROM world_samples WHERE captured_at < ? LIMIT 500)", cutoff);
        prune("DELETE FROM incidents WHERE rowid IN (SELECT rowid FROM incidents WHERE closed_at < ? LIMIT 500)", cutoff);
        prune("DELETE FROM spark_evidence WHERE rowid IN (SELECT rowid FROM spark_evidence WHERE added_at < ? LIMIT 500)", cutoff);
    }

    private void prune(String sql, long cutoff) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, cutoff);
            statement.executeUpdate();
        }
    }

    private static void setMetric(PreparedStatement statement, int index, double value) throws SQLException {
        if (Double.isFinite(value)) statement.setDouble(index, value);
        else statement.setNull(index, Types.DOUBLE);
    }

    private static void setCounter(PreparedStatement statement, int index, long value) throws SQLException {
        if (value >= 0) statement.setLong(index, value);
        else statement.setNull(index, Types.BIGINT);
    }

    void begin() throws SQLException {
        connection.setAutoCommit(false);
    }

    void enqueue(Telemetry.Entry entry) throws SQLException {
        try (var statement = connection.prepareStatement("INSERT INTO cloud_outbox (payload) VALUES (?)")) {
            statement.setString(1, CloudPublisher.JSON.toJson(entry));
            statement.executeUpdate();
        }
    }

    int trimOutbox() throws SQLException {
        try (var statement = connection.createStatement()) {
            return statement.executeUpdate("""
                    DELETE FROM cloud_outbox WHERE seq <= (SELECT max(seq) - 10000 FROM cloud_outbox)
                    """);
        }
    }

    void commit() throws SQLException {
        connection.commit();
    }

    @Override
    public void close() throws SQLException {
        try (connection) {
            if (!connection.getAutoCommit()) connection.rollback();
        }
    }
}
