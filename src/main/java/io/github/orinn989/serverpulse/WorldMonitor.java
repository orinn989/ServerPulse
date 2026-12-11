package io.github.orinn989.serverpulse;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class WorldMonitor implements Listener {
    private static final int TRACKING_LIMIT = 32768;
    private static final int MAX_WORLDS = 64;
    private final Map<UUID, Counters> worlds = new ConcurrentHashMap<>();
    private volatile List<Observations.WorldTotals> latest = List.of();

    private static final class Counters {
        final String name;
        final Set<Long> chunks = new HashSet<>();
        final Map<UUID, Integer> entities = new HashMap<>();
        long living;
        long mobs;
        long items;
        long villagers;
        boolean limited;

        Counters(String name) { this.name = name; }

        synchronized void chunk(long key, boolean loaded) {
            if (!loaded) chunks.remove(key);
            else if (chunks.size() < TRACKING_LIMIT) chunks.add(key);
            else limited = true;
        }

        synchronized void add(UUID id, int mask) {
            if (entities.size() >= TRACKING_LIMIT) limited = true;
            else if (entities.putIfAbsent(id, mask) == null) adjust(mask, 1);
        }

        synchronized void remove(UUID id) {
            Integer mask = entities.remove(id);
            if (mask != null) adjust(mask, -1);
        }

        private void adjust(int mask, int delta) {
            if ((mask & 1) != 0) living += delta;
            if ((mask & 2) != 0) mobs += delta;
            if ((mask & 4) != 0) items += delta;
            if ((mask & 8) != 0) villagers += delta;
        }

        synchronized Observations.WorldTotals snapshot(long time) {
            return new Observations.WorldTotals(UUID.randomUUID().toString(), time, name,
                    chunks.size(), living, mobs, items, villagers, limited);
        }
    }

    List<Observations.WorldTotals> snapshot(long time) {
        var result = new ArrayList<Observations.WorldTotals>(worlds.size());
        for (var world : worlds.values()) result.add(world.snapshot(time));
        latest = List.copyOf(result);
        return latest;
    }

    List<Observations.WorldTotals> latest() { return latest; }

    void observeWorld(World world) {
        counters(world);
    }

    private Counters counters(World world) {
        UUID id = world.getUID();
        var existing = worlds.get(id);
        if (existing != null) return existing;
        String name = world.getName();
        synchronized (worlds) {
            if (worlds.size() >= MAX_WORLDS) return worlds.get(id);
            return worlds.computeIfAbsent(id, key -> new Counters(name));
        }
    }

    private static long key(Chunk chunk) {
        return ((long) chunk.getX() << 32) | Integer.toUnsignedLong(chunk.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        var world = counters(event.getWorld());
        if (world != null) world.chunk(key(event.getChunk()), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        var world = worlds.get(event.getWorld().getUID());
        if (world != null) world.chunk(key(event.getChunk()), false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityAdd(EntityAddToWorldEvent event) {
        Entity entity = event.getEntity();
        int mask = (entity instanceof LivingEntity ? 1 : 0) | (entity instanceof Mob ? 2 : 0)
                | (entity instanceof Item ? 4 : 0) | (entity instanceof Villager ? 8 : 0);
        if (mask == 0) return;
        var world = counters(event.getWorld());
        if (world != null) world.add(entity.getUniqueId(), mask);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityRemove(EntityRemoveFromWorldEvent event) {
        var world = worlds.get(event.getWorld().getUID());
        if (world != null) world.remove(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnload(WorldUnloadEvent event) {
        worlds.remove(event.getWorld().getUID());
    }
}
