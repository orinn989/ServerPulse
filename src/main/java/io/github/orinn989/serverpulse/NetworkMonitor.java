package io.github.orinn989.serverpulse;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Arrays;
import java.util.Collection;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;

final class NetworkMonitor implements Listener {
    private static final int SAMPLE_LIMIT = 64;
    private final AtomicLong denied = new AtomicLong();
    private final AtomicLong loginDenied = new AtomicLong();
    private final AtomicLong timedOut = new AtomicLong();
    private final AtomicLong kicked = new AtomicLong();
    private final AtomicLong other = new AtomicLong();
    private final Set<UUID> pendingPings = ConcurrentHashMap.newKeySet();
    private final Semaphore pingSlots = new Semaphore(2 * SAMPLE_LIMIT);
    private volatile Observations.Network latest;
    private PingWindow previous;
    private int cursor;

    private static final class PingWindow {
        final long started;
        final int online;
        final int[] values = new int[SAMPLE_LIMIT];
        int count;

        PingWindow(long started, int online) { this.started = started; this.online = online; }

        synchronized void record(int ping) {
            if (ping >= 0 && count < values.length) values[count++] = ping;
        }

        synchronized int[] snapshot() {
            return Arrays.copyOf(values, count);
        }
    }

    Observations.Network collect(Collection<? extends Player> players, Platform platform, long now) {
        PingWindow finished = previous;
        int online = players.size();
        var pending = new PingWindow(now, online);
        previous = pending;
        int start = online == 0 ? 0 : cursor % online;
        int upper = Math.min(online, start + SAMPLE_LIMIT);
        int wrap = Math.max(0, start + SAMPLE_LIMIT - online);
        int index = 0;
        int scheduled = 0;
        for (Player player : players) {
            if ((index >= start && index < upper) || index < Math.min(start, wrap)) {
                schedule(player, platform, pending);
                if (++scheduled == SAMPLE_LIMIT) break;
            }
            index++;
        }
        cursor = online == 0 ? 0 : (start + SAMPLE_LIMIT) % online;
        int[] ping = finished == null ? new int[0] : finished.snapshot();
        Arrays.sort(ping);
        latest = new Observations.Network(UUID.randomUUID().toString(), now, ping.length,
                finished == null ? online : finished.online,
                percentile(ping, 50), percentile(ping, 95), denied.getAndSet(0), loginDenied.getAndSet(0),
                timedOut.getAndSet(0), kicked.getAndSet(0), other.getAndSet(0),
                finished == null ? -1 : Math.max(0, now - finished.started));
        return latest;
    }

    Observations.Network latest() { return latest; }

    private void schedule(Player player, Platform platform, PingWindow window) {
        UUID id = player.getUniqueId();
        if (!pingSlots.tryAcquire()) return;
        if (!pendingPings.add(id)) {
            pingSlots.release();
            return;
        }
        Runnable completed = () -> {
            if (pendingPings.remove(id)) pingSlots.release();
        };
        try {
            if (!platform.onPlayer(player, active -> {
                try {
                    window.record(active.getPing());
                } finally {
                    completed.run();
                }
            }, completed)) completed.run();
        } catch (RuntimeException failure) {
            completed.run();
            throw failure;
        }
    }

    static int percentile(int[] sorted, int percentile) {
        if (sorted.length == 0) return -1;
        return sorted[(sorted.length * percentile + 99) / 100 - 1];
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) denied.incrementAndGet();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLogin(PlayerLoginEvent event) {
        if (event.getResult() != PlayerLoginEvent.Result.ALLOWED) loginDenied.incrementAndGet();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        switch (event.getReason().name()) {
            case "TIMED_OUT" -> timedOut.incrementAndGet();
            case "KICKED" -> kicked.incrementAndGet();
            default -> other.incrementAndGet();
        }
    }
}
