package io.github.orinn989.serverpulse;

import com.sun.management.OperatingSystemMXBean;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;

final class Observations {
    sealed interface Event permits Tick, Fault, Network, WorldTotals {}
    record Tick(long time, long sequence, double tps1, double tps5, double tps15, double mspt,
                int players, long peakTickCount) implements Event {}
    record Fault(String id, long time, String fingerprint, String owner, String exceptionType) implements Event {}
    record Network(String id, long time, int sampledPlayers, int onlinePlayers, int p50Millis, int p95Millis,
                   long preLoginDenied, long loginDenied, long timedOut, long kicked, long otherDisconnects,
                   long sampleAgeMs) implements Event {}
    record WorldTotals(String id, long time, String world, long chunks, long living, long mobs,
                       long items, long villagers, boolean limited) implements Event {}
    record Jvm(long uptimeMs, long heapUsed, long heapMax, long nonHeapUsed, double processCpuPercent,
               long gcCollections, long gcTimeMs, long usableDisk) {
        double heapPercent() {
            return heapMax > 0 ? heapUsed * 100.0 / heapMax : Double.NaN;
        }
    }

    static Jvm jvm(Path path) {
        var memory = ManagementFactory.getMemoryMXBean();
        var heap = memory.getHeapMemoryUsage();
        var os = ManagementFactory.getOperatingSystemMXBean();
        double cpu = os instanceof OperatingSystemMXBean extended ? extended.getProcessCpuLoad() : -1;
        long gcCount = -1;
        long gcTime = -1;
        for (var collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            long count = collector.getCollectionCount();
            if (count >= 0) gcCount = Math.max(0, gcCount) + count;
            long elapsed = collector.getCollectionTime();
            if (elapsed >= 0) gcTime = Math.max(0, gcTime) + elapsed;
        }
        long disk;
        try {
            disk = Files.getFileStore(path).getUsableSpace();
        } catch (IOException ignored) {
            disk = -1;
        }
        return new Jvm(ManagementFactory.getRuntimeMXBean().getUptime(), heap.getUsed(), heap.getMax(),
                memory.getNonHeapMemoryUsage().getUsed(), cpu < 0 ? Double.NaN : cpu * 100, gcCount, gcTime, disk);
    }

    private Observations() {}
}
