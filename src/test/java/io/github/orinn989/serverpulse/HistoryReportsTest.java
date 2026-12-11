package io.github.orinn989.serverpulse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class HistoryReportsTest {
    @TempDir Path directory;

    @Test
    void exportsMetricsAndBacksUpPriorSchemaWithoutDroppingEvidence() throws Exception {
        var file = directory.resolve("history.sqlite");
        var sqlite = new SQLiteDataSource();
        sqlite.setUrl("jdbc:sqlite:" + file);
        try (var db = new HistoryDatabase(file)) {
            db.begin();
            db.insert("prior-sample", new Observations.Tick(100, 1, 20, 20, 20, 53, 2, 0),
                    new Observations.Jvm(1000, 100, 150, 20, Double.NaN, 0, 0, -1), 100);
            db.save(new IncidentRules.Change(IncidentRules.Signal.MSPT, "incident-1", true, 100, 53));
            db.commit();
        }
        try (var db = sqlite.getConnection(); var statement = db.createStatement()) {
            statement.execute("DROP TABLE spark_evidence");
            statement.execute("DROP TABLE cloud_outbox");
            statement.execute("DROP TABLE network_samples");
            statement.execute("DROP TABLE world_samples");
            statement.execute("PRAGMA user_version=1");
        }
        try (var migrated = new HistoryDatabase(file)) {
            assertEquals("incident-1", migrated.states().get(IncidentRules.Signal.MSPT).openId());
        }
        var reports = new HistoryReports(directory);
        assertTrue(reports.attachSpark("https://spark.lucko.me/TestOnly42").contains("attached"));
        assertTrue(reports.diagnose().contains("Operator Spark reference"));
        reports.export();
        assertTrue(Files.readString(directory.resolve("metrics.csv")).contains("100,20.0,53.0"));
        reports.backup();
        try (var backup = new HistoryDatabase(directory.resolve("history-backup.sqlite"))) {
            assertEquals("incident-1", backup.states().get(IncidentRules.Signal.MSPT).openId());
        }
    }
}
