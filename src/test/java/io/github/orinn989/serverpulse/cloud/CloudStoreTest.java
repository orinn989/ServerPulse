package io.github.orinn989.serverpulse.cloud;

import io.github.orinn989.serverpulse.protocol.Telemetry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CloudStoreTest {
    @Test
    void rejectsMalformedTelemetryBeforePersistence() {
        var bad = new Telemetry.Sample("not-an-id", 10, 20.0, Double.POSITIVE_INFINITY, 1, null, null);
        assertFalse(new Telemetry(List.of(new Telemetry.Entry(bad, null))).valid(100));
        var good = new Telemetry.Sample(UUID.randomUUID().toString() + "-1", 10, 20.0, 10.0, 1, null, null);
        assertTrue(new Telemetry(List.of(new Telemetry.Entry(good, null))).valid(100));
        assertFalse(new Telemetry(List.of(new Telemetry.Entry(good,
                new Telemetry.Incident(UUID.randomUUID().toString(), "MSPT", 10, true, 55)))).valid(100));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SP_TEST_POSTGRES_URL", matches = "jdbc:postgresql:.*")
    void isolatesTenantsReplaysEventsAndRejectsARevokedKey() throws Exception {
        var store = new CloudStore(System.getenv("SP_TEST_POSTGRES_URL"),
                System.getenv("SP_TEST_POSTGRES_USER"), System.getenv("SP_TEST_POSTGRES_PASSWORD"));
        store.initialize();
        String first = "first-" + UUID.randomUUID();
        String second = "second-" + UUID.randomUUID();
        var adminA = store.authenticate(store.operator(first, CloudStore.Role.ADMIN).token());
        var adminB = store.authenticate(store.operator(second, CloudStore.Role.ADMIN).token());
        var machine = store.authenticate(store.enroll(adminA, "survival", "Survival A").token());
        store.enroll(adminB, "survival", "Survival B");
        String sampleId = UUID.randomUUID().toString() + "-1";
        String incidentId = UUID.randomUUID().toString();
        var batch = new Telemetry(List.of(
                new Telemetry.Entry(new Telemetry.Sample(sampleId, 100, 20.0, 57.0, 5, 40.0, null), null),
                new Telemetry.Entry(null, new Telemetry.Incident(incidentId, "MSPT", 200, false, 35)),
                new Telemetry.Entry(null, new Telemetry.Incident(incidentId, "MSPT", 100, true, 57))));
        store.ingest(machine, batch);
        store.ingest(machine, batch);
        assertEquals(1, store.samples(adminA, "survival", Long.MAX_VALUE, "").size());
        assertEquals(Long.valueOf(200), store.incidents(adminA, "survival").getFirst().closedAt());
        assertEquals("Survival B", store.servers(adminB).getFirst().label());
        assertTrue(store.samples(adminB, "survival", Long.MAX_VALUE, "").isEmpty());
        assertTrue(store.incidents(adminB, "survival").isEmpty());
        assertNotNull(store.rotate(adminA, "survival", true));
        assertEquals("28000", assertThrows(SQLException.class, () -> store.ingest(machine, batch)).getSQLState());
        assertEquals("rotate", store.audit(adminA).getFirst().action());
        assertTrue(store.revokeOperator(first, adminA.keyId()));
    }
}
