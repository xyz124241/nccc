package de.neptun.tab;

import de.neptun.core.Module;
import de.neptun.core.NeptunCore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * Tab-Liste + Sidebar pro Gruppe und pro Welt.
 * Gruppe = LuckPerms-Gruppe (Berechtigung group.<name>), die erste passende aus "groups" in der config.yml gewinnt.
 */
public final class NeptunTab extends Module implements Listener, TabCompleter {
   private static final MiniMessage MM = MiniMessage.miniMessage();
   private final Map<UUID, Scoreboard> boards = new HashMap<>();
   private int taskId = -1;

   public NeptunTab(NeptunCore host) {
      super(host, "tab");
   }

   @Override
   public String[] commands() {
      return new String[]{"ntab"};
   }

   @Override
   public String legacyFolder() {
      return "NeptunTab";
   }

   @Override
   public void onEnable() {
      saveDefaultConfig();
      getConfig().setDefaults(new org.bukkit.configuration.file.YamlConfiguration());
      getServer().getPluginManager().registerEvents(this, host());
      startTask();
      refreshAll();
      getLogger().info("[tab] Tab-Gruppen aktiv: " + groupNames());
   }

   @Override
   public void onDisable() {
      if (taskId != -1) Bukkit.getScheduler().cancelTask(taskId);
      for (Player p : Bukkit.getOnlinePlayers()) {
         p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
         p.playerListName(null);
      }
      boards.clear();
   }

   @Override
   public void onReload() {
      reloadConfig();
      getConfig().setDefaults(new org.bukkit.configuration.file.YamlConfiguration());
      if (taskId != -1) Bukkit.getScheduler().cancelTask(taskId);
      startTask();
      refreshAll();
   }

   private void startTask() {
      long ticks = Math.max(20L, getConfig().getLong("refresh-ticks", 40L));
      taskId = Bukkit.getScheduler().runTaskTimer(host(), this::refreshAll, ticks, ticks).getTaskId();
   }

   private void refreshAll() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         try {
            apply(p);
         } catch (Throwable t) {
            getLogger().warning("[tab] Fehler bei " + p.getName() + ": " + t);
         }
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      Bukkit.getScheduler().runTaskLater(host(), this::refreshAll, 5L);
   }

   @EventHandler
   public void onWorld(PlayerChangedWorldEvent e) {
      apply(e.getPlayer());
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      boards.remove(e.getPlayer().getUniqueId());
      Bukkit.getScheduler().runTaskLater(host(), this::refreshAll, 5L);
   }

   // ---------------------------------------------------------------- Gruppen

   private List<String> groupNames() {
      ConfigurationSection s = getConfig().getConfigurationSection("groups");
      return s == null ? List.of() : new ArrayList<>(s.getKeys(false));
   }

   /** Erste passende Gruppe der config.yml (Reihenfolge = Prioritaet). null = keine. */
   private String groupOf(Player p) {
      for (String g : groupNames()) {
         String perm = getConfig().getString("groups." + g + ".permission", "group." + g);
         if (p.hasPermission(perm)) return g;
      }
      return null;
   }

   private int indexOf(String group) {
      return group == null ? 99 : Math.min(98, groupNames().indexOf(group));
   }

   /** Weltname -> Config-Schluessel: erst exakter Name, dann Hauptwelt (pvp_nether -> pvp). */
   private String worldKey(World w) {
      String n = w.getName();
      if (getConfig().isConfigurationSection("worlds." + n)) return n;
      for (String suf : new String[]{"_nether", "_the_end", "_end"}) {
         if (n.endsWith(suf)) {
            String base = n.substring(0, n.length() - suf.length());
            if (getConfig().isConfigurationSection("worlds." + base)) return base;
         }
      }
      return null;
   }

   /** Sucht einen Wert (header/footer/sidebar) in der Reihenfolge Welt+Gruppe, Gruppe, Welt, default. */
   private ConfigurationSection find(String what, String group, String world) {
      String[] paths = new String[]{
         world != null && group != null ? "worlds." + world + ".groups." + group + "." + what : null,
         group != null ? "groups." + group + "." + what : null,
         world != null ? "worlds." + world + "." + what : null,
         "default." + what
      };
      for (String p : paths) {
         if (p != null && getConfig().contains(p)) return getConfig().getConfigurationSection(p) != null ? getConfig().getConfigurationSection(p) : holder(p);
      }
      return null;
   }

   private ConfigurationSection holder(String path) {
      org.bukkit.configuration.MemoryConfiguration m = new org.bukkit.configuration.MemoryConfiguration();
      m.set("lines", getConfig().getStringList(path));
      return m;
   }

   private List<String> lines(String what, String group, String world) {
      ConfigurationSection s = find(what, group, world);
      return s == null ? List.of() : s.getStringList("lines");
   }

   // ---------------------------------------------------------------- Anwenden

   private void apply(Player p) {
      String group = groupOf(p);
      String wk = worldKey(p.getWorld());
      String groupLabel = group == null ? getConfig().getString("no-group-name", "Spieler") : group;

      // Header / Footer
      Component h = render(joined(lines("header", group, wk)), p, groupLabel);
      Component f = render(joined(lines("footer", group, wk)), p, groupLabel);
      p.sendPlayerListHeaderAndFooter(h, f);

      Scoreboard board = boards.computeIfAbsent(p.getUniqueId(), k -> Bukkit.getScoreboardManager().getNewScoreboard());
      if (p.getScoreboard() != board) p.setScoreboard(board);

      if (getConfig().getBoolean("tablist-names.enabled", true)) updateTeams(board);
      updateSidebar(p, board, group, wk, groupLabel);
   }

   /** Teams = Sortierung + Prefix in der Tab-Liste und ueber dem Kopf. */
   private void updateTeams(Scoreboard board) {
      Map<String, List<Player>> byTeam = new HashMap<>();
      Map<String, String> prefixOf = new HashMap<>();
      for (Player o : Bukkit.getOnlinePlayers()) {
         String g = groupOf(o);
         String team = String.format("%02d_%s", indexOf(g), g == null ? "none" : g);
         if (team.length() > 16) team = team.substring(0, 16);
         byTeam.computeIfAbsent(team, k -> new ArrayList<>()).add(o);
         String pre = g == null ? getConfig().getString("no-group-prefix", "") : getConfig().getString("groups." + g + ".prefix", "");
         prefixOf.put(team, pre);
      }
      for (Team t : new ArrayList<>(board.getTeams())) {
         if (t.getName().matches("\\d\\d_.*") && !byTeam.containsKey(t.getName())) t.unregister();
      }
      for (Map.Entry<String, List<Player>> en : byTeam.entrySet()) {
         Team t = board.getTeam(en.getKey());
         if (t == null) t = board.registerNewTeam(en.getKey());
         t.prefix(MM.deserialize(prefixOf.get(en.getKey())));
         for (Player o : en.getValue()) {
            if (!t.hasEntry(o.getName())) t.addEntry(o.getName());
         }
         for (String entry : new ArrayList<>(t.getEntries())) {
            Player pl = Bukkit.getPlayerExact(entry);
            if (pl == null || !en.getValue().contains(pl)) t.removeEntry(entry);
         }
      }
   }

   private void updateSidebar(Player p, Scoreboard board, String group, String wk, String groupLabel) {
      ConfigurationSection sb = find("sidebar", group, wk);
      boolean on = sb != null && getConfig().getBoolean("sidebar.enabled", true) && sb.getBoolean("enabled", true);
      Objective obj = board.getObjective("neptun_side");
      if (!on) {
         if (obj != null) obj.unregister();
         return;
      }
      String title = sb.getString("title", "<aqua><bold>NEPTUN");
      Component titleC = render(title, p, groupLabel);
      if (obj == null) {
         obj = board.registerNewObjective("neptun_side", Criteria.DUMMY, titleC);
         obj.setDisplaySlot(DisplaySlot.SIDEBAR);
      } else {
         obj.displayName(titleC);
      }
      List<String> ls = sb.getStringList("lines");
      int n = Math.min(15, ls.size());
      for (int i = 0; i < 15; i++) {
         String entry = ChatColor.values()[i].toString() + ChatColor.RESET;
         Team t = board.getTeam("line" + i);
         if (i >= n) {
            if (t != null) {
               board.resetScores(entry);
               t.unregister();
            }
            continue;
         }
         if (t == null) t = board.registerNewTeam("line" + i);
         if (!t.hasEntry(entry)) t.addEntry(entry);
         t.prefix(render(ls.get(i), p, groupLabel));
         obj.getScore(entry).setScore(n - i);
      }
   }

   private static String joined(List<String> l) {
      return String.join("\n", l);
   }

   private Component render(String text, Player p, String group) {
      String t = text
         .replace("<player>", p.getName())
         .replace("<world>", p.getWorld().getName())
         .replace("<online>", Integer.toString(Bukkit.getOnlinePlayers().size()))
         .replace("<max>", Integer.toString(Bukkit.getMaxPlayers()))
         .replace("<group>", group)
         .replace("<ping>", Integer.toString(p.getPing()));
      if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
         try {
            t = Papi.set(p, t);
         } catch (Throwable ignored) {
         }
      }
      return MM.deserialize(t);
   }

   /** Eigene Klasse, damit PlaceholderAPI nur geladen wird, wenn es installiert ist. */
   private static final class Papi {
      static String set(Player p, String s) {
         return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(p, s);
      }
   }

   // ---------------------------------------------------------------- Befehl

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      if (!sender.hasPermission("neptuntab.admin")) {
         sender.sendMessage(MM.deserialize("<red>Dazu hast du keine Berechtigung."));
         return true;
      }
      if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
         onReload();
         sender.sendMessage(MM.deserialize("<green>NeptunTab neu geladen. Gruppen: <white>" + String.join(", ", groupNames())));
         return true;
      }
      if (args.length >= 1 && args[0].equalsIgnoreCase("groups")) {
         sender.sendMessage(MM.deserialize("<aqua>Gruppen (Reihenfolge = Prioritaet): <white>" + String.join(", ", groupNames())));
         return true;
      }
      if (args.length >= 2 && args[0].equalsIgnoreCase("sidebar")) {
         boolean on = args[1].equalsIgnoreCase("on");
         getConfig().set("sidebar.enabled", on);
         saveConfig();
         refreshAll();
         sender.sendMessage(MM.deserialize("<green>Sidebar " + (on ? "an" : "aus") + "."));
         return true;
      }
      sender.sendMessage(MM.deserialize("<aqua>/ntab reload <gray>- Konfiguration neu laden"));
      sender.sendMessage(MM.deserialize("<aqua>/ntab groups <gray>- Gruppen anzeigen"));
      sender.sendMessage(MM.deserialize("<aqua>/ntab sidebar on|off <gray>- Sidebar global"));
      return true;
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
      if (args.length == 1) return List.of("reload", "groups", "sidebar");
      if (args.length == 2 && args[0].equalsIgnoreCase("sidebar")) return List.of("on", "off");
      return List.of();
   }
}
