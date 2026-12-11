package io.github.orinn989.serverpulse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Path;

import static io.github.orinn989.serverpulse.IncidentRules.Signal.MSPT;
import static org.junit.jupiter.api.Assertions.*;

class HistoryDatabaseTest {
    @TempDir Path directory;

    @Test
    void restartsWithOneOpenIncidentAndDeduplicatesObservationIds() throws Exception {
        Path file = directory.resolve("history.sqlite");
        var tick = new Observations.Tick(100, 1, 20, 20, 20, 52, 2, 1);
        var jvm = new Observations.Jvm(1000, 100, 150, 20, Double.NaN, 0, 0, -1);
        var fault = new Observations.Fault("fault-1", 100, "signature", "Example", "TestException");
        try (var db = new HistoryDatabase(file)) {
            db.begin();
            assertTrue(db.insert("sample-1", tick, jvm, 105));
            db.insert(fault);
            db.save(new IncidentRules.Change(MSPT, "incident-1", true, 100, 52));
            db.commit();
        }
        try (var db = new HistoryDatabase(file)) {
            assertEquals("incident-1", db.states().get(MSPT).openId());
            db.begin();
            assertFalse(db.insert("sample-1", tick, jvm, 106));
            db.insert(fault);
            db.save(new IncidentRules.Change(MSPT, "incident-1", false, 200, 35));
            db.commit();
            assertTrue(db.states().isEmpty());
        }
        var reader = new SQLiteDataSource();
        reader.setUrl("jdbc:sqlite:" + file);
        try (var connection = reader.getConnection(); var statement = connection.createStatement();
             var row = statement.executeQuery("""
                     SELECT cpu_percent, usable_disk, (SELECT count(*) FROM faults), (SELECT closed_at FROM incidents)
                     FROM samples WHERE id = 'sample-1'
                     """)) {
            assertTrue(row.next());
            assertNull(row.getObject(1));
            assertNull(row.getObject(2));
            assertEquals(1, row.getInt(3));
            assertEquals(200, row.getInt(4));
        }
    }

    @Test
    void closingUncommittedBatchDoesNotPersistIncident() throws Exception {
        Path file = directory.resolve("rollback.sqlite");
        try (var db = new HistoryDatabase(file)) {
            db.begin();
            db.save(new IncidentRules.Change(MSPT, "uncommitted", true, 100, 52));
        }
        try (var db = new HistoryDatabase(file)) {
            assertTrue(db.states().isEmpty());
        }
    }
}
