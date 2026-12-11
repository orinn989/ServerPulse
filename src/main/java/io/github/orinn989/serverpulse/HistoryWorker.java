package io.github.orinn989.serverpulse;

import io.github.orinn989.serverpulse.protocol.Telemetry;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;
import java.util.logging.Logger;

final class HistoryWorker implements AutoCloseable {
    record Summary(Observations.Tick tick, Observations.Jvm jvm, int activeIncidents) {}

    private final ArrayBlockingQueue<Observations.Event> queue;
    private final LongAdder dropped = new LongAdder();
    private final Path file;
    private final IncidentRules rules;
    private final int periodMillis;
    private final long retentionMillis;
    private final Consumer<IncidentRules.Change> alerts;
    private final Logger log;
    private final Thread worker;
    private final String session = UUID.randomUUID().toString();
    private final List<Observations.Event> batch = new ArrayList<>(64);
    private volatile long stopBy = Long.MAX_VALUE;
    private volatile String health = "starting";
    private volatile Summary summary;
    private long faultWindowStart = System.nanoTime();
    private int acceptedFaults;
    private boolean cloudEnabled;
    private final LongAdder cloudDropped = new LongAdder();

    HistoryWorker(Path directory, PulseSettings settings, Consumer<IncidentRules.Change> alerts, Logger log) {
        file = directory.resolve("history.sqlite");
        queue = new ArrayBlockingQueue<>(settings.queueCapacity());
        rules = settings.rules();
        periodMillis = settings.period() * 1000;
        retentionMillis = Duration.ofDays(settings.retentionDays()).toMillis();
        this.alerts = alerts;
        this.log = log;
        worker = Thread.ofPlatform().daemon().name("ServerPulse-history").unstarted(this::run);
    }

    void start() {
        worker.start();
    }

    void offer(Observations.Event event) {
        if (stopBy == Long.MAX_VALUE && !queue.offer(event)) dropped.increment();
    }

    synchronized boolean acceptFault() {
        if (stopBy != Long.MAX_VALUE) return false;
        long now = System.nanoTime();
        if (now - faultWindowStart >= TimeUnit.MINUTES.toNanos(1)) {
            faultWindowStart = now;
            acceptedFaults = 0;
        }
        if (acceptedFaults >= 120) {
            dropped.increment();
            return false;
        }
        acceptedFaults++;
        return true;
    }

    String health() { return health; }
    long dropped() { return dropped.sum(); }
    Summary summary() { return summary; }
    long cloudDropped() { return cloudDropped.sum(); }
    void enableCloud() { cloudEnabled = true; }

    boolean awaitTermination(Duration timeout) throws InterruptedException {
        return worker.join(timeout);
    }

    private void run() {
        try {
            while (running()) {
                try (var db = new HistoryDatabase(file)) {
                    write(db);
                } catch (SQLException failure) {
                    if (!health.equals("degraded")) {
                        log.warning("SQLite unavailable. Retrying bounded batches (error code " + failure.getErrorCode() + ").");
                    }
                    health = "degraded";
                    Thread.sleep(500);
                }
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException failure) {
            log.warning("History worker stopped: " + failure.getClass().getSimpleName());
        } finally {
            health = "stopped";
            if (!batch.isEmpty() || !queue.isEmpty()) {
                log.warning("History shutdown left " + (batch.size() + queue.size()) + " unwritten observations.");
            }
        }
    }

    private void write(HistoryDatabase db) throws SQLException, InterruptedException {
        var states = db.states();
        long previousSequence = 0;
        long previousJvm = 0;
        long previousNetwork = 0;
        long pruneAt = 0;
        health = "ready";
        while (running()) {
            long now = System.currentTimeMillis();
            if (batch.isEmpty()) {
                var first = queue.poll(200, TimeUnit.MILLISECONDS);
                if (first != null) {
                    batch.add(first);
                    queue.drainTo(batch, 63);
                }
            }
            if (batch.isEmpty() && now < pruneAt) continue;
            db.begin();
            var changes = new ArrayList<IncidentRules.Change>();
            Summary pendingSummary = null;
            for (var event : batch) {
                switch (event) {
                    case Observations.Fault fault -> db.insert(fault);
                    case Observations.Network network -> {
                        if (db.insert(network)) {
                            long gap = network.time() - previousNetwork;
                            double observation = network.sampledPlayers() >= 5 && network.p95Millis() >= 0
                                    && network.sampleAgeMs() >= 0 && network.sampleAgeMs() <= 2L * periodMillis
                                    ? network.p95Millis() : Double.NaN;
                            apply(db, states, changes, IncidentRules.Signal.LATENCY_P95,
                                    observation, network.time(), gap > 0 && gap <= 2L * periodMillis);
                            previousNetwork = network.time();
                        }
                    }
                    case Observations.WorldTotals world -> db.insert(world);
                    case Observations.Tick tick -> { }
                }
                if (!(event instanceof Observations.Tick tick)) continue;
                long jvmTime = System.currentTimeMillis();
                var jvm = Observations.jvm(file);
                String id = session + "-" + tick.sequence();
                if (!db.insert(id, tick, jvm, jvmTime)) continue;
                if (cloudEnabled) db.enqueue(new Telemetry.Entry(new Telemetry.Sample(id, tick.time(),
                        nullable(tick.tps1()), nullable(tick.mspt()), tick.players(),
                        nullable(jvm.heapPercent()), nullable(jvm.processCpuPercent())), null));
                // The Paper scheduler slows with the server. Sequence gaps indicate lost samples.
                boolean continuous = previousSequence > 0 && tick.sequence() == previousSequence + 1;
                apply(db, states, changes, IncidentRules.Signal.MSPT, tick.mspt(), tick.time(), continuous);
                previousSequence = tick.sequence();
                long jvmGap = jvmTime - previousJvm;
                if (jvmTime - tick.time() <= 2L * periodMillis && jvmGap >= periodMillis / 2L) {
                    apply(db, states, changes, IncidentRules.Signal.HEAP_PERCENT, jvm.heapPercent(), jvmTime,
                            jvmGap <= 2L * periodMillis);
                    previousJvm = jvmTime;
                }
                pendingSummary = new Summary(tick, jvm, 0);
            }
            if (now >= pruneAt) {
                db.prune(now - retentionMillis);
                pruneAt = now + Duration.ofMinutes(1).toMillis();
            }
            int trimmed = cloudEnabled ? db.trimOutbox() : 0;
            db.commit();
            cloudDropped.add(trimmed);
            batch.clear();
            Summary latest = pendingSummary == null ? summary : pendingSummary;
            if (latest != null) {
                summary = new Summary(latest.tick(), latest.jvm(),
                        (int) states.values().stream().filter(state -> state.openId() != null).count());
            }
            for (var change : changes) alerts.accept(change);
        }
    }

    private void apply(HistoryDatabase db, EnumMap<IncidentRules.Signal, IncidentRules.State> states,
                       List<IncidentRules.Change> changes, IncidentRules.Signal signal,
                       double value, long time, boolean continuous) throws SQLException {
        var previous = states.getOrDefault(signal, IncidentRules.State.CLEAR);
        var decision = rules.evaluate(signal, previous, value, time, continuous);
        if (decision.change() != null) {
            db.save(decision.change());
            if (cloudEnabled) {
                var change = decision.change();
                db.enqueue(new Telemetry.Entry(null, new Telemetry.Incident(change.id(),
                        signal.name(), time, change.opened(), value)));
            }
            changes.add(decision.change());
        }
        states.put(signal, decision.state());
    }

    private boolean running() {
        long deadline = stopBy;
        return deadline == Long.MAX_VALUE || (System.nanoTime() < deadline && (!queue.isEmpty() || !batch.isEmpty()));
    }

    private static Double nullable(double value) {
        return Double.isFinite(value) ? value : null;
    }

    @Override
    public void close() {
        stopBy = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
    }
}
