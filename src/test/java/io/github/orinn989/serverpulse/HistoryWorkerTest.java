package io.github.orinn989.serverpulse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static io.github.orinn989.serverpulse.IncidentRules.Signal.MSPT;
import static org.junit.jupiter.api.Assertions.*;

class HistoryWorkerTest {
    @TempDir Path directory;

    @Test
    void consecutivePaperSamplesOpenAnIncidentEvenWhenLagSlowsSampling() throws Exception {
        var rules = new IncidentRules(new IncidentRules.Threshold(50, 40),
                new IncidentRules.Threshold(100, 95), new IncidentRules.Threshold(250, 180), 2, 2);
        var settings = new PulseSettings(1, 50, 16, 14, rules, false, "UNUSED", 16);
        var changes = new LinkedBlockingQueue<IncidentRules.Change>();
        var worker = new HistoryWorker(directory, settings, changes::add, Logger.getAnonymousLogger());
        long now = System.currentTimeMillis();
        worker.offer(new Observations.Tick(now - 5000, 1, 4, 7, 14, 250, 4, 20));
        worker.offer(new Observations.Tick(now, 2, 4, 7, 14, 245, 4, 20));
        worker.start();
        try {
            var notification = changes.poll(10, TimeUnit.SECONDS);
            assertNotNull(notification);
            assertTrue(notification.opened());
            assertEquals(MSPT, notification.signal());
            try (var db = new HistoryDatabase(directory.resolve("history.sqlite"))) {
                assertEquals(notification.id(), db.states().get(MSPT).openId());
            }
        } finally {
            worker.close();
            assertTrue(worker.awaitTermination(Duration.ofSeconds(5)));
        }
    }
}
