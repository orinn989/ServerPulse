package io.github.orinn989.serverpulse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

final class HeartbeatWriter implements AutoCloseable {
    private final Path target;
    private final Logger logger;
    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("ServerPulse-heartbeat").factory());
    private final long pid = ProcessHandle.current().pid();
    private final long start = ProcessHandle.current().info().startInstant().map(java.time.Instant::toEpochMilli).orElse(0L);
    private volatile long observedAt;
    private boolean failureReported;

    HeartbeatWriter(Path directory, Logger logger) {
        this.target = directory.resolve("heartbeat.properties");
        this.logger = logger;
        executor.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        executor.scheduleWithFixedDelay(() -> publish("ready"), 0, 2, TimeUnit.SECONDS);
    }

    void observed(long timestamp) {
        observedAt = timestamp;
    }

    private void publish(String state) {
        long time = observedAt;
        if (time <= 0 || start <= 0) return;
        String text = "version=1\npid=" + pid + "\nstartedAt=" + start + "\nobservedAt=" + time
                + "\nstate=" + state + "\n";
        Path temporary = null;
        try {
            temporary = Files.createTempFile(target.getParent(), "heartbeat-", ".part");
            Files.writeString(temporary, text, StandardCharsets.US_ASCII);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            failureReported = false;
        } catch (IOException failure) {
            if (!failureReported) logger.warning("Unable to update the local ServerPulse heartbeat.");
            failureReported = true;
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException failure) {
                    if (!failureReported) logger.warning("Unable to clean up a local heartbeat temporary file.");
                    failureReported = true;
                }
            }
        }
    }

    @Override
    public void close() {
        executor.execute(() -> {
            observedAt = System.currentTimeMillis();
            publish("stopping");
        });
        executor.shutdown();
    }
}
