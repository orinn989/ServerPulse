package io.github.orinn989.serverpulse;

import io.papermc.paper.ServerBuildInfo;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.key.Key;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.function.Consumer;

final class Platform {
    private final Plugin plugin;
    private final boolean folia;

    Platform(Plugin plugin) {
        this.plugin = plugin;
        folia = ServerBuildInfo.buildInfo().isBrandCompatible(Key.key("papermc", "folia"));
    }

    boolean folia() { return folia; }

    ScheduledTask globalRepeat(long ticks, Runnable action) {
        return plugin.getServer().getGlobalRegionScheduler().runAtFixedRate(plugin, task -> action.run(), 1, ticks);
    }

    boolean onPlayer(Player player, Consumer<Player> action, Runnable retired) {
        return player.getScheduler().execute(plugin, () -> action.accept(player), retired, 1);
    }

    void reply(CommandSender sender, String message) {
        if (!plugin.isEnabled()) return;
        if (sender instanceof Player player) {
            onPlayer(player, active -> send(active, message), null);
        } else {
            plugin.getServer().getGlobalRegionScheduler().run(plugin, task -> send(sender, message));
        }
    }

    private static void send(CommandSender sender, String message) {
        for (String line : message.split("\n")) sender.sendMessage(line);
    }
}
