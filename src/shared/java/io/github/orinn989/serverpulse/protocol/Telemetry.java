package io.github.orinn989.serverpulse.protocol;

import java.util.List;
import java.util.regex.Pattern;

public record Telemetry(List<Entry> events) {
    public static final int MAX_BATCH = 100;
    private static final Pattern ID = Pattern.compile("[a-f0-9-]{36}(-[0-9]{1,19})?");
    private static final Pattern SLUG = Pattern.compile("[a-z0-9][a-z0-9_-]{0,47}");

    public record Entry(Sample sample, Incident incident) {}
    public record Sample(String id, long capturedAt, Double tps, Double mspt, int players, Double heapPercent,
                         Double cpuPercent) {}
    public record Incident(String id, String signal, long time, boolean opened, double value) {}

    public static boolean slug(String value) { return value != null && SLUG.matcher(value).matches(); }

    public boolean valid(long now) {
        if (events == null || events.isEmpty() || events.size() > MAX_BATCH) return false;
        for (Entry entry : events) {
            if (entry == null || (entry.sample() == null) == (entry.incident() == null)) return false;
            if (entry.sample() != null) {
                Sample s = entry.sample();
                if (!eventId(s.id()) || !time(s.capturedAt(), now) || s.players() < 0 || s.players() > 100000
                        || !metric(s.tps(), 1000) || !metric(s.mspt(), 1e9)
                        || !metric(s.heapPercent(), 1000) || !metric(s.cpuPercent(), 1000)) return false;
            } else {
                Incident i = entry.incident();
                if (!eventId(i.id()) || !time(i.time(), now)
                        || !("MSPT".equals(i.signal()) || "HEAP_PERCENT".equals(i.signal())
                        || "LATENCY_P95".equals(i.signal()))
                        || !metric(i.value(), 1e9)) return false;
            }
        }
        return true;
    }

    public static boolean eventId(String value) { return value != null && ID.matcher(value).matches(); }

    private static boolean time(long millis, long now) {
        return millis > 0 && millis <= now + 300000;
    }

    private static boolean metric(Double value, double maximum) {
        return value == null || (Double.isFinite(value) && value >= 0 && value <= maximum);
    }
}
