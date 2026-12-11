package io.github.orinn989.serverpulse;

import jdk.jfr.FlightRecorder;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordingFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

final class JfrCapture implements AutoCloseable {
    private final Path directory;
    private final AtomicBoolean active = new AtomicBoolean();
    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("ServerPulse-jfr").factory());
    private Recording recording;
    private volatile String latest = "";

    JfrCapture(Path directory) {
        this.directory = directory;
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    }

    boolean capture(Consumer<String> reply) {
        if (!active.compareAndSet(false, true)) return false;
        executor.execute(() -> begin(reply));
        return true;
    }

    String latest() { return latest; }

    private void begin(Consumer<String> reply) {
        try {
            if (!FlightRecorder.isAvailable()) throw new IllegalStateException("JFR unavailable");
            recording = new Recording();
            recording.enable("jdk.GCPhasePause").withThreshold(Duration.ofMillis(1)).withoutStackTrace();
            recording.enable("jdk.ObjectAllocationSample").with("throttle", "100/s").withoutStackTrace();
            recording.setMaxSize(8L * 1024 * 1024);
            recording.start();
            executor.schedule(() -> finish(reply), 30, TimeUnit.SECONDS);
        } catch (RuntimeException failure) {
            closeRecording();
            reply.accept("ServerPulse | JFR capture could not start.");
        }
    }

    private void finish(Consumer<String> reply) {
        Path file = null;
        try {
            recording.stop();
            file = Files.createTempFile(directory, "profile-", ".jfr");
            recording.dump(file);
            long pauses = 0;
            long maxPauseNanos = 0;
            long allocations = 0;
            try (var reader = new RecordingFile(file)) {
                while (reader.hasMoreEvents()) {
                    var event = reader.readEvent();
                    switch (event.getEventType().getName()) {
                        case "jdk.GCPhasePause" -> {
                            pauses++;
                            maxPauseNanos = Math.max(maxPauseNanos, event.getDuration().toNanos());
                        }
                        case "jdk.ObjectAllocationSample" -> allocations++;
                        default -> { }
                    }
                }
            }
            latest = String.format(Locale.ROOT, "JFR 30s ending %s | pauses ≥1 ms: %d | max %.2f ms | allocation samples: %d",
                    Instant.now(), pauses, maxPauseNanos / 1_000_000.0, allocations);
            reply.accept(latest);
        } catch (IOException | RuntimeException failure) {
            reply.accept("ServerPulse | JFR capture could not be summarized.");
        } finally {
            closeRecording();
            if (file != null) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException failure) {
                    reply.accept("ServerPulse | Temporary JFR file could not be removed.");
                }
            }
        }
    }

    private void closeRecording() {
        if (recording != null) {
            recording.close();
            recording = null;
        }
        active.set(false);
    }

    @Override
    public void close() {
        executor.execute(this::closeRecording);
        executor.shutdown();
    }
}
