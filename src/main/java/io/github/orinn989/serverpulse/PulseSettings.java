package io.github.orinn989.serverpulse;

import org.bukkit.configuration.file.FileConfiguration;

record PulseSettings(int period, double spikeMs, int queueCapacity, int retentionDays,
                     IncidentRules rules, boolean discordEnabled, String webhookVariable, int discordCapacity) {
    static PulseSettings read(FileConfiguration config) {
        var tick = new IncidentRules.Threshold(number(config, "incidents.mspt-open", 1, 60000),
                number(config, "incidents.mspt-close", 0, 60000));
        var heap = new IncidentRules.Threshold(number(config, "incidents.heap-open-percent", 1, 100),
                number(config, "incidents.heap-close-percent", 0, 100));
        var ping = new IncidentRules.Threshold(number(config, "incidents.ping-open-ms", 1, 60000),
                number(config, "incidents.ping-close-ms", 0, 60000));
        var rules = new IncidentRules(tick, heap, ping, integer(config, "incidents.open-samples", 1, 120),
                integer(config, "incidents.close-samples", 1, 120));
        String variable = config.getString("discord.webhook-environment-variable", "");
        if (!variable.matches("[A-Za-z_][A-Za-z0-9_]{0,127}")) {
            throw new IllegalArgumentException("Invalid discord.webhook-environment-variable");
        }
        return new PulseSettings(integer(config, "sampling.period-seconds", 1, 60),
                number(config, "sampling.tick-spike-ms", 1, 60000),
                integer(config, "storage.queue-capacity", 16, 16384),
                integer(config, "storage.retention-days", 1, 365), rules,
                config.getBoolean("discord.enabled"), variable, integer(config, "discord.queue-capacity", 1, 128));
    }

    private static int integer(FileConfiguration config, String path, int min, int max) {
        if (!config.isInt(path)) {
            throw new IllegalArgumentException("Expected integer for " + path);
        }
        return (int) number(config, path, min, max);
    }

    private static double number(FileConfiguration config, String path, double min, double max) {
        Object value = config.get(path);
        if (!(value instanceof Number number) || !Double.isFinite(number.doubleValue())
                || number.doubleValue() < min || number.doubleValue() > max) {
            throw new IllegalArgumentException("Invalid value for " + path + " (range " + min + "–" + max + ")");
        }
        return number.doubleValue();
    }
}
