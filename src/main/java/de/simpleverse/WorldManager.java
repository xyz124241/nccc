package de.simpleverse;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.World.Environment;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

public final class WorldManager {
   public static final List<String> META_KEYS = List.of("alias", "mode", "gamemode", "pvp", "difficulty", "nether", "end", "autoload");
   private final SimpleVerse pl;
   private final File file;
   private YamlConfiguration cfg;

   public WorldManager(SimpleVerse var1) {
      this.pl = var1;
      this.file = new File(var1.getDataFolder(), "worlds.yml");
   }

   public void load() {
      this.cfg = YamlConfiguration.loadConfiguration(this.file);

      for (World var2 : Bukkit.getWorlds()) {
         this.ensure(var2);
      }

      ConfigurationSection var6 = this.cfg.getConfigurationSection("worlds");
      if (var6 != null) {
         for (String var3 : new ArrayList<String>(var6.getKeys(false))) {
            if (Bukkit.getWorld(var3) == null && var6.getBoolean(var3 + ".autoload", true)) {
               try {
                  this.createFromConfig(var3);
               } catch (Exception var5) {
                  this.pl.getLogger().warning("Could not load world " + var3 + ": " + var5.getMessage());
               }
            }
         }
      }

      for (World var9 : Bukkit.getWorlds()) {
         this.applySettings(var9);
      }

      this.save();
   }

   public void save() {
      try {
         this.cfg.save(this.file);
      } catch (IOException var2) {
         this.pl.getLogger().warning("worlds.yml could not be saved: " + var2.getMessage());
      }
   }

   private String path(String var1) {
      return "worlds." + var1;
   }

   private void ensure(World var1) {
      String var2 = this.path(var1.getName());
      if (!this.cfg.contains(var2)) {
         this.cfg.set(var2 + ".env", var1.getEnvironment().name());
         this.cfg.set(var2 + ".type", "NORMAL");
         this.cfg.set(var2 + ".mode", this.pl.getConfig().getString("default-mode", "last"));
         this.cfg.set(var2 + ".autoload", true);
         String var3 = var1.getName();
         String var4 = stripDim(var3);
         switch (var1.getEnvironment()) {
            case NORMAL:
               if (Bukkit.getWorld(var3 + "_nether") != null) {
                  this.cfg.set(var2 + ".nether", var3 + "_nether");
               }

               if (Bukkit.getWorld(var3 + "_the_end") != null) {
                  this.cfg.set(var2 + ".end", var3 + "_the_end");
               } else if (Bukkit.getWorld(var3 + "_end") != null) {
                  this.cfg.set(var2 + ".end", var3 + "_end");
               }
               break;
            case NETHER:
               if (Bukkit.getWorld(var4) != null && !var4.equals(var3)) {
                  this.cfg.set(var2 + ".nether", var4);
               }
               break;
            case THE_END:
               if (Bukkit.getWorld(var4) != null && !var4.equals(var3)) {
                  this.cfg.set(var2 + ".end", var4);
               }
         }
      }
   }

   private WorldCreator creator(String var1) {
      String var2 = this.path(var1);
      WorldCreator var3 = new WorldCreator(var1);
      var3.environment(Environment.valueOf(this.cfg.getString(var2 + ".env", "NORMAL")));
      String var4 = this.cfg.getString(var2 + ".type", "NORMAL");
      if (var4.equals("VOID")) {
         var3.generator(new VoidGenerator());
      } else {
         var3.type(WorldType.valueOf(var4));
      }

      if (this.cfg.contains(var2 + ".seed")) {
         var3.seed(this.cfg.getLong(var2 + ".seed"));
      }

      return var3;
   }

   private World createFromConfig(String var1) {
      World var2 = this.creator(var1).createWorld();
      if (var2 == null) {
         throw new IllegalStateException("World could not be created");
      } else {
         this.applySettings(var2);
         return var2;
      }
   }

   /** Registriert eine bereits abgelegte Welt (Ordner liegt schon am richtigen Ort) und laedt sie. */
   public String registerImported(String name, Environment env) {
      if (Bukkit.getWorld(name) != null) {
         return "Welt ist schon geladen.";
      }
      String p = this.path(name);
      this.cfg.set(p + ".env", env.name());
      this.cfg.set(p + ".type", "NORMAL");
      this.cfg.set(p + ".mode", this.pl.getConfig().getString("default-mode", "last"));
      this.cfg.set(p + ".autoload", true);
      try {
         this.createFromConfig(name);
      } catch (Exception e) {
         this.cfg.set(p, null);
         return "Fehler beim Laden: " + e.getMessage();
      }
      this.save();
      return null;
   }

   /** Verknuepft Nether/End (other) mit der Hauptwelt (base). dim = "nether" oder "end". */
   public void linkDimension(World base, String dim, World other) {
      String b = this.path(base.getName());
      String o = this.path(other.getName());
      this.cfg.set(b + "." + dim, other.getName());
      this.cfg.set(b + "." + dim + "-world", other.getName());
      this.cfg.set(o + "." + dim, base.getName());
      this.cfg.set(o + ".disabled", null);
      this.save();
   }

   private static String stripDim(String n) {
      String l = n.toLowerCase(Locale.ROOT);
      for (String suf : new String[]{"_nether", "_the_end", "_end"}) {
         if (l.endsWith(suf)) return n.substring(0, n.length() - suf.length());
      }
      return n;
   }

   /**
    * Gruppen-Schluessel einer Welt: Hauptwelt, Nether und End liefern denselben Wert.
    * Gleicher Wert = gleicher Chat, gleiches Inventar/Op/Gamemode.
    */
   public String groupKey(String name) {
      String fixed = this.pl.getConfig().getString("state-groups." + name);
      if (fixed != null) {
         return fixed;
      }
      String env = this.cfg.getString(this.path(name) + ".env", "NORMAL");
      if (env.equals("NETHER") || env.equals("THE_END")) {
         String back = this.cfg.getString(this.path(name) + (env.equals("NETHER") ? ".nether" : ".end"));
         if (back != null && !back.equals(name)) {
            return this.pl.getConfig().getString("state-groups." + back, back);
         }
         String base = stripDim(name);
         if (!base.equals(name) && (Bukkit.getWorld(base) != null || this.cfg.contains(this.path(base)))) {
            return this.pl.getConfig().getString("state-groups." + base, base);
         }
      }
      return name;
   }

   public boolean sameGroup(World a, World b) {
      return a.equals(b) || this.groupKey(a.getName()).equals(this.groupKey(b.getName()));
   }

   public String create(String var1, Environment var2, String var3, Long var4, boolean var5) {
      if (!var1.matches("[A-Za-z0-9_\\-]+")) {
         return "Invalid name (allowed: letters, numbers, _ and -).";
      } else if (Bukkit.getWorld(var1) != null) {
         return "This world is already loaded.";
      } else {
         File var6 = new File(Bukkit.getWorldContainer(), var1);
         if (var5 && !new File(var6, "level.dat").exists()) {
            return "No world folder '" + var1 + "' with a level.dat found.";
         } else if (!var5 && var6.exists()) {
            return "A folder '" + var1 + "' already exists. Use /mv import.";
         } else {
            String var7 = this.path(var1);
            this.cfg.set(var7 + ".env", var2.name());
            this.cfg.set(var7 + ".type", var3);
            if (var4 != null) {
               this.cfg.set(var7 + ".seed", var4);
            }

            this.cfg.set(var7 + ".mode", this.pl.getConfig().getString("default-mode", "last"));
            this.cfg.set(var7 + ".autoload", true);

            try {
               World var8 = this.createFromConfig(var1);
               if (var3.equals("VOID") && !var5) {
                  for (int var9 = -1; var9 <= 1; var9++) {
                     for (int var10 = -1; var10 <= 1; var10++) {
                        var8.getBlockAt(var9, 63, var10).setType(Material.STONE);
                     }
                  }

                  this.setSpawn(var8, new Location(var8, 0.5, 64.0, 0.5));
               }
            } catch (Exception var12) {
               this.cfg.set(var7, null);
               return "Error: " + var12.getMessage();
            }

            this.save();
            if (!var5 && var2 == Environment.NORMAL && !var3.equals("VOID")) {
               World var13 = Bukkit.getWorld(var1);

               for (String var15 : List.of("nether", "end")) {
                  String var11 = this.setDimension(var13, var15, true);
                  if (var11 != null) {
                     this.pl.getLogger().warning("Dimension " + var15 + " for " + var1 + ": " + var11);
                  }
               }
            }

            return null;
         }
      }
   }

   public String setDimension(World var1, String var2, boolean var3) {
      String var4 = this.path(var1.getName());
      if (!var3) {
         String var9 = this.cfg.getString(var4 + "." + var2 + "-world", this.cfg.getString(var4 + "." + var2));
         if (var9 != null) {
            this.cfg.set(var4 + "." + var2 + "-world", var9);
            this.cfg.set(this.path(var9) + ".disabled", true);
         }

         this.cfg.set(var4 + "." + var2, null);
         this.save();
         return null;
      } else if (var1.getEnvironment() != Environment.NORMAL) {
         return "This only works in normal worlds.";
      } else {
         boolean var5 = var2.equals("nether");
         String var6 = this.cfg.getString(var4 + "." + var2 + "-world", var1.getName() + (var5 ? "_nether" : "_the_end"));
         if (Bukkit.getWorld(var6) == null) {
            String var7;
            if (this.cfg.contains(this.path(var6))) {
               var7 = this.load(var6);
            } else {
               boolean var8 = new File(Bukkit.getWorldContainer(), var6).exists();
               var7 = this.create(var6, var5 ? Environment.NETHER : Environment.THE_END, "NORMAL", var1.getSeed(), var8);
            }

            if (var7 != null) {
               return var7;
            }
         }

         this.cfg.set(var4 + "." + var2, var6);
         this.cfg.set(var4 + "." + var2 + "-world", var6);
         this.cfg.set(this.path(var6) + "." + var2, var1.getName());
         this.cfg.set(this.path(var6) + ".disabled", null);
         this.save();
         return null;
      }
   }

   public boolean isDisabledDimension(World var1) {
      return this.cfg.getBoolean(this.path(var1.getName()) + ".disabled", false);
   }

   public boolean isLocked(World var1) {
      return this.cfg.getBoolean(this.path(var1.getName()) + ".locked", false);
   }

   public void setLocked(World var1, boolean var2) {
      this.cfg.set(this.path(var1.getName()) + ".locked", var2 ? true : null);
      this.save();
   }

   public String load(String var1) {
      if (Bukkit.getWorld(var1) != null) {
         return "World is already loaded.";
      } else if (!this.cfg.contains(this.path(var1))) {
         return "Unknown world. Use /mv import " + var1;
      } else {
         try {
            this.createFromConfig(var1);
         } catch (Exception var3) {
            return "Error: " + var3.getMessage();
         }

         this.cfg.set(this.path(var1) + ".autoload", true);
         this.save();
         return null;
      }
   }

   private String evacuate(World var1) {
      if (var1.equals(Bukkit.getWorlds().get(0))) {
         return "The main world cannot be unloaded.";
      } else {
         Location var2 = this.lobby();
         if (var2.getWorld().equals(var1)) {
            return "The lobby is in this world. Set a new lobby first.";
         } else {
            for (Player var4 : new ArrayList<Player>(var1.getPlayers())) {
               var4.teleport(var2);
            }

            return null;
         }
      }
   }

   public String unload(String var1) {
      World var2 = Bukkit.getWorld(var1);
      if (var2 == null) {
         return "World is not loaded.";
      } else {
         String var3 = this.evacuate(var2);
         if (var3 != null) {
            return var3;
         } else if (!Bukkit.unloadWorld(var2, true)) {
            return "World could not be unloaded.";
         } else {
            this.cfg.set(this.path(var2.getName()) + ".autoload", false);
            this.save();
            return null;
         }
      }
   }

   public String delete(String var1) {
      World var3 = Bukkit.getWorld(var1);
      String var4 = var1;
      if (var3 != null) {
         var4 = var3.getName();
         String var5 = this.evacuate(var3);
         if (var5 != null) {
            return var5;
         }

         if (!Bukkit.unloadWorld(var3, false)) {
            return "World could not be unloaded.";
         }
      } else if (!this.cfg.contains(this.path(var1))) {
         return "Unknown world.";
      }

      File var2;
      if ((var2 = new File(Bukkit.getWorldContainer(), var4)).exists()) {
         try (Stream<java.nio.file.Path> var11 = Files.walk(var2.toPath())) {
            var11.sorted(Comparator.reverseOrder()).forEach(var0 -> var0.toFile().delete());
         } catch (IOException var10) {
            return "Folder could not be deleted: " + var10.getMessage();
         }
      }

      this.cfg.set(this.path(var4), null);
      this.save();
      return null;
   }

   public World find(String var1) {
      if (var1 != null && !var1.isEmpty()) {
         World var2 = Bukkit.getWorld(var1);
         if (var2 != null) {
            return var2;
         } else {
            for (World var4 : Bukkit.getWorlds()) {
               String var5 = this.alias(var4);
               if (var5 != null && normalize(var5).equalsIgnoreCase(var1)) {
                  return var4;
               }
            }

            return null;
         }
      } else {
         return null;
      }
   }

   private static String normalize(String var0) {
      return var0.replaceAll("&[0-9a-fk-orA-FK-OR]", "").replace(' ', '_');
   }

   public String shortAlias(World var1) {
      String var2 = this.alias(var1);
      return var2 == null ? null : normalize(var2);
   }

   public String alias(World var1) {
      return this.cfg.getString(this.path(var1.getName()) + ".alias");
   }

   public String displayName(World var1) {
      String var2 = this.alias(var1);
      return var2 != null ? var2 : var1.getName();
   }

   public String mode(World var1) {
      return this.cfg.getString(this.path(var1.getName()) + ".mode", "last");
   }

   public GameMode gamemode(World var1) {
      String var2 = this.cfg.getString(this.path(var1.getName()) + ".gamemode", this.pl.getConfig().getString("default-gamemode", "SURVIVAL"));

      try {
         return GameMode.valueOf(var2.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException var4) {
         return GameMode.SURVIVAL;
      }
   }

   public String linkTarget(World var1, String var2) {
      return this.cfg.getString(this.path(var1.getName()) + "." + var2);
   }

   public List<String> configuredNames() {
      ConfigurationSection var1 = this.cfg.getConfigurationSection("worlds");
      return (List<String>)(var1 == null ? List.of() : new ArrayList<>(var1.getKeys(false)));
   }

   public boolean isConfigured(String var1) {
      return this.cfg.contains(this.path(var1));
   }

   public String env(String var1) {
      return this.cfg.getString(this.path(var1) + ".env", "?");
   }

   public List<String> completions() {
      LinkedHashSet<String> var1 = new LinkedHashSet<>();

      for (World var3 : Bukkit.getWorlds()) {
         var1.add(var3.getName());
         String var4 = this.alias(var3);
         if (var4 != null) {
            var1.add(normalize(var4));
         }
      }

      return new ArrayList<>(var1);
   }

   public Location spawn(World var1) {
      Location var2 = Locs.de(this.cfg.getString(this.path(var1.getName()) + ".spawn"));
      if (var2 != null) {
         return var2;
      } else {
         Location var3 = var1.getSpawnLocation();
         return var3.add(0.5, 0.0, 0.5);
      }
   }

   public void setSpawn(World var1, Location var2) {
      this.cfg.set(this.path(var1.getName()) + ".spawn", Locs.ser(var2));
      var1.setSpawnLocation(var2);
      this.save();
   }

   public Location lobby() {
      Location var1 = Locs.de(this.cfg.getString("lobby"));
      return var1 != null ? var1 : this.spawn((World)Bukkit.getWorlds().get(0));
   }

   public boolean hasLobby() {
      return Locs.de(this.cfg.getString("lobby")) != null;
   }

   public void setLobby(Location var1) {
      this.cfg.set("lobby", Locs.ser(var1));
      this.save();
   }

   public void applySettings(World var1) {
      String var2 = this.path(var1.getName());
      var1.setPVP(this.cfg.getBoolean(var2 + ".pvp", true));
      String var3 = this.cfg.getString(var2 + ".difficulty");
      if (var3 != null) {
         try {
            var1.setDifficulty(Difficulty.valueOf(var3));
         } catch (IllegalArgumentException var5) {
         }
      }
   }

   public String setMeta(World var1, String var2, String var3) {
      String var4 = this.path(var1.getName()) + "." + var2;
      boolean var5 = var3.equals("-");
      String var6 = var2.toLowerCase(Locale.ROOT);
      switch (var6) {
         case "alias":
            this.cfg.set(var4, var5 ? null : var3);
            break;
         case "mode":
            if (!var3.equalsIgnoreCase("spawn") && !var3.equalsIgnoreCase("last")) {
               return "Allowed: spawn, last";
            }

            this.cfg.set(var4, var3.toLowerCase(Locale.ROOT));
            break;
         case "gamemode":
            try {
               this.cfg.set(var4, GameMode.valueOf(var3.toUpperCase(Locale.ROOT)).name());
               break;
            } catch (IllegalArgumentException var10) {
               return "Allowed: survival, creative, adventure, spectator";
            }
         case "pvp":
         case "autoload":
            if (!var3.equalsIgnoreCase("true") && !var3.equalsIgnoreCase("false")) {
               return "Allowed: true, false";
            }

            this.cfg.set(var4, Boolean.parseBoolean(var3));
            break;
         case "difficulty":
            try {
               this.cfg.set(var4, Difficulty.valueOf(var3.toUpperCase(Locale.ROOT)).name());
               break;
            } catch (IllegalArgumentException var9) {
               return "Allowed: peaceful, easy, normal, hard";
            }
         case "nether":
         case "end":
            if (var5) {
               this.cfg.set(var4, null);
            } else {
               World var8 = this.find(var3);
               if (var8 == null) {
                  return "Target world not found.";
               }

               this.cfg.set(var4, var8.getName());
            }
            break;
         default:
            return "Unknown key. Possible: " + String.join(", ", META_KEYS);
      }

      this.applySettings(var1);
      this.save();
      return null;
   }

   public Map<String, Object> metaView(World var1) {
      LinkedHashMap<String, Object> var2 = new LinkedHashMap<>();
      String var3 = this.path(var1.getName());
      var2.put("alias", this.cfg.getString(var3 + ".alias", "-"));
      var2.put("mode", this.mode(var1));
      var2.put("gamemode", this.gamemode(var1).name().toLowerCase(Locale.ROOT));
      var2.put("pvp", this.cfg.getBoolean(var3 + ".pvp", true));
      var2.put("difficulty", var1.getDifficulty().name().toLowerCase(Locale.ROOT));
      var2.put("nether", this.cfg.getString(var3 + ".nether", "-"));
      var2.put("end", this.cfg.getString(var3 + ".end", "-"));
      var2.put("autoload", this.cfg.getBoolean(var3 + ".autoload", true));
      var2.put("locked", this.isLocked(var1));
      var2.put("disabled", this.isDisabledDimension(var1));
      return var2;
   }
}
