package de.neptun.guard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Hardcore worlds: after dying a player is a spectator until the revive time is over. */
public class Hardcore implements Listener {

    private final NeptunGuard plugin;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID, String> diedIn = new HashMap<>();

    public Hardcore(NeptunGuard plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "revive.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin.host(), this::tick, 20L, 20L);
    }

    private void save() {
        try {
            file.getParentFile().mkdirs();
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save revive.yml: " + ex.getMessage());
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        String world = p.getWorld().getName();
        if (plugin.rules().hardcore(world)) {
            diedIn.put(p.getUniqueId(), world);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        String world = diedIn.remove(p.getUniqueId());
        if (world == null) {
            return;
        }
        long at = System.currentTimeMillis() + plugin.rules().reviveMinutes(world) * 60_000L;
        data.set("revive." + p.getUniqueId() + ".world", world);
        data.set("revive." + p.getUniqueId() + ".at", at);
        save();
        Bukkit.getScheduler().runTaskLater(plugin.host(), () -> p.setGameMode(GameMode.SPECTATOR), 2L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (data.contains("revive." + p.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(plugin.host(), () -> p.setGameMode(GameMode.SPECTATOR), 2L);
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            String key = "revive." + p.getUniqueId();
            if (!data.contains(key)) {
                continue;
            }
            long at = data.getLong(key + ".at");
            if (now >= at) {
                revive(p);
            } else {
                p.sendActionBar(Component.text("Revival in " + format((at - now + 999) / 1000), NamedTextColor.GRAY));
            }
        }
    }

    /** Brings a dead hardcore player back right now. */
    public boolean revive(Player p) {
        String key = "revive." + p.getUniqueId();
        if (!data.contains(key)) {
            return false;
        }
        String worldName = data.getString(key + ".world", "");
        data.set(key, null);
        save();
        p.setGameMode(GameMode.SURVIVAL);
        World w = Bukkit.getWorld(worldName);
        if (w != null) {
            p.teleport(w.getSpawnLocation());
        }
        p.sendMessage(Gui.gray("You are alive again."));
        return true;
    }

    private static String format(long seconds) {
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
    }
}
