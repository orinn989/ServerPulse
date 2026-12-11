package io.github.orinn989.serverpulse;

import com.destroystokyo.paper.event.server.ServerExceptionEvent;
import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.destroystokyo.paper.exception.ServerPluginException;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class ServerPulsePlugin extends JavaPlugin implements Listener {
    private final Properties build = new Properties();
    private final NetworkMonitor network = new NetworkMonitor();
    private final WorldMonitor worlds = new WorldMonitor();
    private Platform platform;
    private HistoryReports reports;
    private HeartbeatWriter heartbeat;
    private CloudPublisher cloud;
    private JfrCapture profiler;
    private ThreadPoolExecutor reportWorker;
    private PulseSettings settings;
    private HistoryWorker history;
    private DiscordAlerts alerts;
    private ScheduledTask sampler;
    private long tickSpikes;
    private long sequence;
    private long nextWorldCapture;

    @Override
    public void onEnable() {
        try {
            saveDefaultConfig();
            settings = PulseSettings.read(getConfig());
            readBuildInfo();
        } catch (IllegalArgumentException | IllegalStateException failure) {
            getLogger().severe(failure.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        if (settings.discordEnabled()) {
            try {
                alerts = new DiscordAlerts(System.getenv(settings.webhookVariable()), settings.discordCapacity());
            } catch (IllegalArgumentException failure) {
                getLogger().warning("Discord alerts disabled: " + failure.getMessage());
            }
        }

        history = new HistoryWorker(getDataFolder().toPath(), settings, change -> {
            if (alerts != null) alerts.offer(change);
        }, getLogger());
        if (getConfig().getBoolean("cloud.enabled")) {
            try {
                cloud = new CloudPublisher(getDataFolder().toPath(), System.getenv("SERVERPULSE_CLOUD_URL"),
                        getConfig().getString("cloud.server-id"), System.getenv("SERVERPULSE_CLOUD_TOKEN"));
                history.enableCloud();
            } catch (IllegalArgumentException invalid) {
                getLogger().warning("Cloud sync disabled: " + invalid.getMessage());
            }
        }
        history.start();
        if (cloud != null) cloud.start();
        platform = new Platform(this);
        heartbeat = new HeartbeatWriter(getDataFolder().toPath(), getLogger());
        if (getConfig().getBoolean("diagnostics.jfr-enabled")) profiler = new JfrCapture(getDataFolder().toPath());
        reports = new HistoryReports(getDataFolder().toPath());
        reportWorker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(4),
                Thread.ofPlatform().daemon().name("ServerPulse-reports").factory());
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(network, this);
        getServer().getPluginManager().registerEvents(worlds, this);
        Objects.requireNonNull(getCommand("serverpulse")).setExecutor((sender, command, label, args) -> {
            if (args.length > 2) return false;
            if (args.length == 2) {
                if (!args[0].equalsIgnoreCase("spark")) return false;
                String reference = args[1];
                if (!reference.matches("https://spark\\.lucko\\.me/[A-Za-z0-9]{6,32}")) {
                    sender.sendMessage("ServerPulse | Enter a Spark report link from spark.lucko.me.");
                    return true;
                }
                report(sender, () -> reports.attachSpark(reference), true);
                return true;
            }
            return switch (args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT)) {
                case "status" -> { showStatus(sender); yield true; }
                case "version", "info" -> { showBuild(sender); yield true; }
                case "diagnose" -> {
                    report(sender, () -> {
                        String details = reports.diagnose();
                        String profile = profiler == null ? "" : profiler.latest();
                        return profile.isEmpty() ? details : details + "\nRecent on-demand profile | " + profile;
                    }, false);
                    yield true;
                }
                case "export" -> { report(sender, reports::export, true); yield true; }
                case "backup" -> { report(sender, reports::backup, true); yield true; }
                case "profile" -> { profile(sender); yield true; }
                case "worlds" -> { showWorlds(sender); yield true; }
                default -> false;
            };
        });
        long interval = settings.period() * 20L;
        sampler = platform.globalRepeat(interval, this::capture);
    }

    @Override
    public void onDisable() {
        HandlerList.unregisterAll((Listener) this);
        HandlerList.unregisterAll(network);
        HandlerList.unregisterAll(worlds);
        if (sampler != null) sampler.cancel();
        if (history != null) history.close();
        if (alerts != null) alerts.close();
        if (heartbeat != null) heartbeat.close();
        if (cloud != null) cloud.close();
        if (profiler != null) profiler.close();
        if (reportWorker != null) reportWorker.shutdownNow();
    }

    @EventHandler
    public void onTickEnd(ServerTickEndEvent event) {
        if (!platform.folia() && event.getTickDuration() >= settings.spikeMs()) tickSpikes++;
    }

    @EventHandler
    public void onServerException(ServerExceptionEvent event) {
        var fault = event.getException();
        if (!(fault instanceof ServerPluginException pluginError)) return;
        var plugin = pluginError.getResponsiblePlugin();
        if (plugin == this || !history.acceptFault()) return;
        String owner = safeIdentifier(plugin.getName());
        Throwable cause = pluginError.getCause();
        Throwable captured = cause == null ? pluginError : cause;
        String type = safeIdentifier(captured.getClass().getName());
        var stack = captured.getStackTrace();
        var signature = new StringBuilder(owner).append('/').append(type);
        for (int index = 0; index < Math.min(6, stack.length); index++) {
            signature.append('/').append(safeIdentifier(stack[index].getClassName()))
                    .append('.').append(safeIdentifier(stack[index].getMethodName()));
        }
        history.offer(new Observations.Fault(UUID.randomUUID().toString(), System.currentTimeMillis(),
                fingerprint(signature.toString()), owner, type));
    }

    private void capture() {
        boolean folia = platform.folia();
        double[] tps = folia ? new double[0] : getServer().getTPS();
        long now = System.currentTimeMillis();
        heartbeat.observed(now);
        var players = getServer().getOnlinePlayers();
        history.offer(new Observations.Tick(now, ++sequence,
                tps(tps, 0), tps(tps, 1), tps(tps, 2), folia ? Double.NaN : getServer().getAverageTickTime(),
                players.size(), folia ? -1 : tickSpikes));
        tickSpikes = 0;
        history.offer(network.collect(players, platform, now));
        if (now >= nextWorldCapture) {
            nextWorldCapture = now + 30_000;
            for (var world : getServer().getWorlds()) worlds.observeWorld(world);
            for (var world : worlds.snapshot(now)) history.offer(world);
        }
    }

    private static double tps(double[] values, int index) {
        return values.length > index && values[index] >= 0 ? values[index] : Double.NaN;
    }

    private void showStatus(CommandSender sender) {
        String discord = alerts == null ? "inactive" : "failed/dropped=" + alerts.failed();
        sender.sendMessage("ServerPulse | SQLite " + history.health() + " | dropped observations "
                + history.dropped() + " | Discord " + discord);
        if (cloud != null) sender.sendMessage("Cloud sync " + cloud.health() + " | outbox drops " + history.cloudDropped());
        var summary = history.summary();
        if (summary == null) return;
        var tick = summary.tick();
        var jvm = summary.jvm();
        long age = Math.max(0, System.currentTimeMillis() - tick.time()) / 1000;
        sender.sendMessage("TPS 1m/5m/15m " + metric(tick.tps1()) + "/" + metric(tick.tps5()) + "/" + metric(tick.tps15())
                + " | MSPT " + metric(tick.mspt()) + " | Players " + tick.players() + " | Sample age " + age + "s");
        sender.sendMessage("Heap " + metric(jvm.heapPercent()) + "% | Process CPU " + metric(jvm.processCpuPercent())
                + "% | Tick spikes " + (tick.peakTickCount() >= 0 ? tick.peakTickCount() : "unavailable")
                + " | Open incidents " + summary.activeIncidents());
        var latency = network.latest();
        if (latency != null && latency.sampledPlayers() > 0) {
            sender.sendMessage("Player ping p50/p95 " + latency.p50Millis() + "/" + latency.p95Millis()
                    + "ms | Coverage " + latency.sampledPlayers() + "/" + latency.onlinePlayers()
                    + " | Sample age " + (latency.sampleAgeMs() / 1000) + "s");
        }
    }

    private static String metric(double value) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%.1f", value) : "unavailable";
    }

    private void showWorlds(CommandSender sender) {
        var snapshots = worlds.latest();
        if (snapshots.isEmpty()) {
            sender.sendMessage("ServerPulse | Waiting for observed world activity.");
            return;
        }
        sender.sendMessage("ServerPulse | World totals observed since plugin start");
        snapshots.stream().sorted(java.util.Comparator.comparingLong(Observations.WorldTotals::chunks).reversed())
                .limit(8).forEach(world -> sender.sendMessage(world.world() + " | chunks " + world.chunks()
                        + " | mobs " + world.mobs() + " | items " + world.items() + " | villagers "
                        + world.villagers() + (world.limited() ? " | tracking capacity reached" : "")));
    }

    @FunctionalInterface
    private interface Report {
        String generate() throws IOException, SQLException;
    }

    private void profile(CommandSender sender) {
        if (!sender.hasPermission("serverpulse.manage")) {
            sender.sendMessage("ServerPulse | Missing serverpulse.manage permission.");
        } else if (profiler == null) {
            sender.sendMessage("ServerPulse | JFR is disabled. Set diagnostics.jfr-enabled and restart to use this command.");
        } else if (profiler.capture(message -> platform.reply(sender, message))) {
            sender.sendMessage("ServerPulse | Started an on-demand 30-second JFR capture.");
        } else {
            sender.sendMessage("ServerPulse | A JFR capture is already active.");
        }
    }

    private void report(CommandSender sender, Report report, boolean manage) {
        if (manage && !sender.hasPermission("serverpulse.manage")) {
            sender.sendMessage("ServerPulse | Missing serverpulse.manage permission.");
            return;
        }
        try {
            reportWorker.execute(() -> {
                String message;
                try {
                    message = report.generate();
                } catch (IOException | SQLException failure) {
                    message = "ServerPulse | History operation failed. Check storage status and file permissions.";
                }
                platform.reply(sender, message);
            });
        } catch (RejectedExecutionException busy) {
            sender.sendMessage("ServerPulse | Report queue is busy.");
        }
    }

    private void readBuildInfo() {
        try (var stream = getResource("serverpulse-build.properties")) {
            if (stream != null) build.load(stream);
        } catch (IOException exception) {
            getLogger().warning("Build metadata unavailable");
        }
    }

    private void showBuild(CommandSender sender) {
        sender.sendMessage("ServerPulse " + getPluginMeta().getVersion() + " by Simple | " + getServer().getName()
                + " " + getServer().getMinecraftVersion());
        sender.sendMessage("Commit " + build.getProperty("revision", "unknown") + " | Branch "
                + build.getProperty("gitBranch", "unknown") + " | Build " + build.getProperty("buildId", "local"));
        sender.sendMessage("Java " + Runtime.version().feature() + " | API " + build.getProperty("paperApi", "unknown")
                + " | Gradle " + build.getProperty("gradleVersion", "unknown"));
        sender.sendMessage("Build time (UTC) " + build.getProperty("buildTimestamp", "unknown"));
    }

    private static String safeIdentifier(String value) {
        return value.substring(0, Math.min(value.length(), 128)).replaceAll("[^a-zA-Z0-9_.$<>-]", "_");
    }

    private static String fingerprint(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
