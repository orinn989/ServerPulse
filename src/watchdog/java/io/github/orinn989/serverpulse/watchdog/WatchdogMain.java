package io.github.orinn989.serverpulse.watchdog;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Properties;

public final class WatchdogMain {
    enum ProcessState { LIVE, DEAD, UNKNOWN }
    enum Status { WAITING, READY, STALE, STOPPING, DOWN, SHUTDOWN, UNKNOWN }

    record Heartbeat(long pid, long started, long seen, boolean stopping) {}
    record State(long generation, Status status, long outageStarted, long changedAt) {
        static final State INITIAL = new State(0, Status.WAITING, 0, 0);
    }

    public static void main(String[] args) throws InterruptedException, IOException {
        if (args.length < 2 || args.length > 3) {
            System.err.println("Usage: java -jar watchdog.jar <heartbeat.properties> <state.properties> [stale-seconds]");
            System.exit(2);
        }
        Path heartbeatFile = Path.of(args[0]).toAbsolutePath().normalize();
        Path stateFile = Path.of(args[1]).toAbsolutePath().normalize();
        if (heartbeatFile.equals(stateFile)) throw new IllegalArgumentException("Use separate heartbeat and state files");
        long staleSeconds = args.length == 3 ? Long.parseLong(args[2]) : 30;
        if (staleSeconds < 5 || staleSeconds > 3600) throw new IllegalArgumentException("Stale threshold range is 5–3600 seconds");
        Files.createDirectories(stateFile.getParent());
        try (var guard = java.nio.channels.FileChannel.open(stateFile.resolveSibling(stateFile.getFileName() + ".lock"),
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
             var lock = guard.tryLock()) {
            if (lock == null) throw new IllegalStateException("Another watchdog owns this state file");
            monitor(heartbeatFile, stateFile, staleSeconds);
        }
    }

    private static void monitor(Path heartbeatFile, Path stateFile, long staleSeconds) throws InterruptedException, IOException {
        State state = readState(stateFile);
        boolean unavailable = false;
        while (!Thread.currentThread().isInterrupted()) {
            Heartbeat heartbeat = null;
            try {
                heartbeat = readHeartbeat(heartbeatFile);
                if (unavailable) System.out.println(Instant.now() + " heartbeat file readable");
                unavailable = false;
            } catch (IOException | IllegalArgumentException invalid) {
                if (!unavailable) System.err.println(Instant.now() + " heartbeat unavailable or invalid");
                unavailable = true;
            }
            if (heartbeat != null) {
                long now = System.currentTimeMillis();
                State next = evaluate(state, heartbeat, process(heartbeat), now, staleSeconds * 1000);
                if (!state.equals(next)) {
                    save(stateFile, next);
                    long downtime = next.status() == Status.READY && state.outageStarted() > 0
                            ? Math.max(0, now - state.outageStarted()) : 0;
                    System.out.printf("%s generation=%d status=%s downtime_ms=%d%n", Instant.ofEpochMilli(now),
                            next.generation(), next.status(), downtime);
                    state = next;
                }
            }
            Thread.sleep(2000);
        }
    }

    static State evaluate(State before, Heartbeat heartbeat, ProcessState process, long now, long stale) {
        Status status = switch (process) {
            case DEAD -> heartbeat.stopping() ? Status.SHUTDOWN : Status.DOWN;
            case UNKNOWN -> Status.UNKNOWN;
            case LIVE -> heartbeat.stopping() ? Status.STOPPING
                    : now - heartbeat.seen() > stale ? Status.STALE : Status.READY;
        };
        if (before.generation() == heartbeat.started() && before.status() == status) return before;
        long outage = switch (status) {
            case DOWN, STALE -> before.outageStarted() == 0 ? Math.min(now, heartbeat.seen()) : before.outageStarted();
            case READY, SHUTDOWN -> 0;
            default -> before.outageStarted();
        };
        return new State(heartbeat.started(), status, outage, now);
    }

    private static ProcessState process(Heartbeat heartbeat) {
        try {
            var handle = ProcessHandle.of(heartbeat.pid());
            if (handle.isEmpty()) return ProcessState.DEAD;
            var start = handle.get().info().startInstant();
            if (start.isEmpty()) return ProcessState.UNKNOWN;
            return start.get().toEpochMilli() == heartbeat.started() && handle.get().isAlive()
                    ? ProcessState.LIVE : ProcessState.DEAD;
        } catch (SecurityException denied) {
            return ProcessState.UNKNOWN;
        }
    }

    private static Heartbeat readHeartbeat(Path path) throws IOException {
        var props = read(path);
        if (!"1".equals(props.getProperty("version"))) throw new IllegalArgumentException("Unsupported heartbeat");
        long pid = Long.parseLong(props.getProperty("pid", "0"));
        long started = Long.parseLong(props.getProperty("startedAt", "0"));
        long observed = Long.parseLong(props.getProperty("observedAt", "0"));
        String state = props.getProperty("state");
        if (pid <= 0 || started <= 0 || observed < started || observed > System.currentTimeMillis() + 5000
                || !("ready".equals(state) || "stopping".equals(state))) {
            throw new IllegalArgumentException("Invalid heartbeat");
        }
        return new Heartbeat(pid, started, observed, "stopping".equals(state));
    }

    private static Properties read(Path path) throws IOException {
        var props = new Properties();
        try (var input = Files.newInputStream(path)) {
            byte[] content = input.readNBytes(2049);
            if (content.length > 2048) throw new IOException("File is too large");
            props.load(new java.io.ByteArrayInputStream(content));
        }
        return props;
    }

    private static State readState(Path path) throws IOException {
        if (!Files.exists(path)) return State.INITIAL;
        var props = read(path);
        return new State(Long.parseLong(props.getProperty("generation")), Status.valueOf(props.getProperty("status")),
                Long.parseLong(props.getProperty("outageStarted")), Long.parseLong(props.getProperty("changedAt")));
    }

    private static void save(Path path, State state) throws IOException {
        Path part = Files.createTempFile(path.getParent(), "watchdog-", ".part");
        try {
            Files.writeString(part, "generation=" + state.generation() + "\nstatus=" + state.status()
                    + "\noutageStarted=" + state.outageStarted() + "\nchangedAt=" + state.changedAt() + "\n");
            Files.move(part, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(part);
        }
    }
}
