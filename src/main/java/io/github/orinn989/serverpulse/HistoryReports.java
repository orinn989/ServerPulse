package io.github.orinn989.serverpulse;

import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Locale;

final class HistoryReports {
    private static final Duration EVIDENCE = Duration.ofMinutes(2);
    private static final int EXPORT_ROWS = 10000;
    private final Path directory;

    HistoryReports(Path directory) {
        this.directory = directory.toAbsolutePath();
    }

    Connection readOnly() throws SQLException {
        return open(true);
    }

    private Connection open(boolean readOnly) throws SQLException {
        var config = new SQLiteConfig();
        config.setReadOnly(readOnly);
        config.setBusyTimeout(1000);
        var source = new SQLiteDataSource(config);
        source.setUrl("jdbc:sqlite:" + directory.resolve("history.sqlite"));
        return source.getConnection();
    }

    String attachSpark(String url) throws SQLException {
        try (var connection = open(false); var statement = connection.prepareStatement("""
                INSERT INTO spark_evidence (incident_id, report_url, added_at)
                SELECT id, ?, ? FROM incidents ORDER BY opened_at DESC LIMIT 1
                ON CONFLICT(incident_id) DO UPDATE SET report_url=excluded.report_url, added_at=excluded.added_at
                """)) {
            statement.setString(1, url);
            statement.setLong(2, System.currentTimeMillis());
            return statement.executeUpdate() == 0 ? "ServerPulse | No incident to attach the report to."
                    : "ServerPulse | Spark reference attached to the latest incident.";
        }
    }

    String diagnose() throws SQLException {
        try (var connection = readOnly()) {
            long time;
            var result = new ArrayList<String>();
            try (var statement = connection.createStatement();
                 var row = statement.executeQuery("""
                         SELECT i.id, i.signal, i.opened_at, i.open_value, i.closed_at, s.report_url
                         FROM incidents i LEFT JOIN spark_evidence s ON s.incident_id=i.id
                         ORDER BY i.opened_at DESC LIMIT 1
                         """)) {
                if (!row.next()) return "ServerPulse | No threshold incidents recorded.";
                time = row.getLong("opened_at");
                result.add(String.format(Locale.ROOT, "ServerPulse | %s %s %.1f | %s",
                        row.getString("id"), row.getString("signal"), row.getDouble("open_value"), Instant.ofEpochMilli(time)));
                result.add(row.getObject("closed_at") == null ? "State: open"
                        : "Recovered: " + Instant.ofEpochMilli(row.getLong("closed_at")));
                String spark = row.getString("report_url");
                if (spark != null) result.add("Operator Spark reference: " + spark);
            }
            long start = time - EVIDENCE.toMillis();
            try (var statement = connection.prepareStatement("""
                    SELECT count(*), avg(mspt), avg(cpu_percent),
                        avg(CASE WHEN heap_max > 0 THEN 100.0 * heap_used / heap_max END)
                    FROM samples WHERE captured_at BETWEEN ? AND ?
                    """)) {
                statement.setLong(1, time - Duration.ofMinutes(30).toMillis());
                statement.setLong(2, start - 1);
                try (var row = statement.executeQuery()) {
                    if (row.next() && row.getInt(1) > 0) {
                        result.add("Prior baseline | MSPT " + metric(row.getObject(2))
                                + ", CPU " + metric(row.getObject(3)) + "%, heap " + metric(row.getObject(4)) + "%");
                    }
                }
            }
            try (var statement = connection.prepareStatement("""
                    SELECT owner, count(*) FROM faults WHERE captured_at BETWEEN ? AND ?
                    GROUP BY owner ORDER BY count(*) DESC, owner LIMIT 3
                    """)) {
                statement.setLong(1, start);
                statement.setLong(2, time);
                try (var row = statement.executeQuery()) {
                    while (row.next()) {
                        result.add("Correlated Paper faults: " + row.getString(1) + " × " + row.getLong(2));
                    }
                }
            }
            try (var statement = connection.prepareStatement("""
                    SELECT max(p95_ms), sum(timed_out)
                    FROM network_samples WHERE captured_at BETWEEN ? AND ?
                    """)) {
                statement.setLong(1, start);
                statement.setLong(2, time);
                try (var row = statement.executeQuery()) {
                    if (row.next() && row.getObject(2) != null) {
                        result.add("Network evidence | peak window p95 " + metric(row.getObject(1))
                                + "ms, timeouts " + row.getLong(2));
                    }
                }
            }
            result.add("Confidence: threshold confirmed; correlated signals require investigation.");
            return String.join("\n", result);
        }
    }

    String export() throws IOException, SQLException {
        Path temporary = Files.createTempFile(directory, "metrics-", ".part");
        try {
            try (var file = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8);
                 var connection = readOnly();
                 var query = connection.prepareStatement("""
                         SELECT captured_at, tps_1m, mspt, players, heap_used, heap_max, cpu_percent, gc_time_ms
                         FROM samples ORDER BY captured_at DESC LIMIT ?
                         """)) {
                query.setInt(1, EXPORT_ROWS);
                file.write("captured_at,tps_1m,mspt,players,heap_used,heap_max,cpu_percent,gc_time_ms\n");
                try (var row = query.executeQuery()) {
                    while (row.next()) {
                        for (int col = 1; col <= 8; col++) {
                            if (col > 1) file.write(',');
                            Object value = row.getObject(col);
                            if (value != null) file.write(value.toString());
                        }
                        file.newLine();
                    }
                }
            }
            Files.move(temporary, directory.resolve("metrics.csv"), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            return "ServerPulse | Wrote metrics.csv (up to " + EXPORT_ROWS + " latest samples).";
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    String backup() throws IOException, SQLException {
        Path temporary = Files.createTempFile(directory, "history-", ".part");
        try {
            try (var connection = readOnly(); var query = connection.prepareStatement("VACUUM INTO ?")) {
                query.setString(1, temporary.toString());
                query.execute();
            }
            Files.move(temporary, directory.resolve("history-backup.sqlite"), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            return "ServerPulse | Wrote history-backup.sqlite.";
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String metric(Object value) {
        return value instanceof Number number ? String.format(Locale.ROOT, "%.1f", number.doubleValue()) : "unavailable";
    }
}
