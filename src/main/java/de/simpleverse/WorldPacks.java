package de.simpleverse;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.World.Environment;

/**
 * Welt-Ordner: plugins/NeptunCore/simpleverse/worlds/<name>/
 * Jeden Welt-Ordner (mit level.dat, datapacks, region, DIM-1 ...) hier hineinlegen.
 * Der Ordnername ist der Weltname (/sv <name>). Namen mit _nether / _end / _the_end werden
 * automatisch als Nether/End der Hauptwelt verknuepft (gleicher Chat, gleiches Inventar, gleiche Einstellungen).
 * Funktioniert mit dem alten (Paper bis 1.21) und dem neuen Weltformat (Paper ab 26.1).
 */
public final class WorldPacks {
   private static final Set<String> SKIP = Set.of("session.lock", "uid.dat", "DIM-1", "DIM1", "dimensions", "level.dat", "level.dat_old", "playerdata", "advancements", "stats", "players");
   private final SimpleVerse pl;
   private final File dir;
   private final File done;

   public WorldPacks(SimpleVerse pl) {
      this.pl = pl;
      this.dir = new File(pl.getDataFolder(), "worlds");
      this.done = new File(dir, "_importiert");
      dir.mkdirs();
      File readme = new File(dir, "LIESMICH.txt");
      if (!readme.exists()) {
         try {
            Files.writeString(readme.toPath(),
               "Lege hier fuer JEDE Welt einen Ordner ab. Der Ordnername ist der Weltname.\n"
                  + "Beispiel: worlds/pvp/ (mit level.dat, datapacks, region, DIM-1 usw. darin)\n"
                  + "Dann /mv scan eingeben (oder Server neu starten) -> die Welt wird eingerichtet.\n"
                  + "Spaeter erreichbar mit /sv pvp.\n\n"
                  + "Nether/End: Ordner pvp_nether und pvp_end (oder pvp_the_end) anlegen -> gehoert automatisch zu pvp\n"
                  + "(gleicher Chat, gleiches Inventar/Op/Gamemode, nur andere Dimension).\n"
                  + "Liegt DIM-1 / DIM1 schon im Ordner pvp, werden Nether und End automatisch daraus erzeugt.\n"
                  + "Fertig importierte Ordner landen in _importiert und koennen geloescht werden.\n",
               StandardCharsets.UTF_8);
         } catch (IOException ignored) {
         }
      }
   }

   public File folder() {
      return dir;
   }

   // ------------------------------------------------------------------ Layout

   /** Ordner, in dem Bukkit zusaetzliche Welten ablegt: neu (26.1+) = <level>/dimensions/minecraft, alt = Server-Hauptordner. */
   private File worldsRoot() {
      try {
         Method m = Bukkit.getServer().getClass().getMethod("getLevelDirectory");
         Object o = m.invoke(Bukkit.getServer());
         if (o instanceof Path p) {
            return p.resolve("dimensions").resolve("minecraft").toFile();
         }
      } catch (ReflectiveOperationException | RuntimeException ignored) {
      }
      File main = new File(Bukkit.getWorldContainer(), Bukkit.getWorlds().get(0).getName());
      if (new File(main, "dimensions").isDirectory()) {
         return new File(main, "dimensions/minecraft");
      }
      return Bukkit.getWorldContainer();
   }

   private boolean newLayout() {
      return !worldsRoot().equals(Bukkit.getWorldContainer());
   }

   private static int kind(String n) {
      String s = n.toLowerCase(Locale.ROOT);
      if (s.endsWith("_nether")) return 1;
      if (s.endsWith("_the_end") || s.endsWith("_end")) return 2;
      return 0;
   }

   public static String baseOf(String n) {
      String s = n.toLowerCase(Locale.ROOT);
      for (String suf : new String[]{"_nether", "_the_end", "_end"}) {
         if (s.endsWith(suf)) return n.substring(0, n.length() - suf.length());
      }
      return n;
   }

   // ------------------------------------------------------------------ Import

   public List<String> scan() {
      List<String> out = new ArrayList<>();
      File[] subs = dir.listFiles(f -> f.isDirectory() && !f.getName().startsWith("_") && !f.getName().startsWith("."));
      if (subs == null || subs.length == 0) {
         out.add("Keine neuen Welt-Ordner in plugins/NeptunCore/simpleverse/worlds/ gefunden.");
         return out;
      }
      List<File> list = new ArrayList<>(List.of(subs));
      list.sort(Comparator.comparingInt((File f) -> kind(f.getName())).thenComparing(File::getName));
      for (File f : list) {
         try {
            importOne(f, out);
         } catch (Exception e) {
            out.add(f.getName() + ": Fehler - " + e);
            pl.getLogger().warning("[worlds] " + f.getName() + ": " + e);
         }
      }
      return out;
   }

   private static File firstExisting(File... c) {
      for (File f : c) {
         if (f != null && f.isDirectory()) return f;
      }
      return null;
   }

   private void importOne(File src, List<String> out) throws IOException {
      String name = src.getName();
      if (!name.matches("[A-Za-z0-9_\\-]+")) {
         out.add(name + ": Ungueltiger Name (erlaubt: Buchstaben, Zahlen, _ und -).");
         return;
      }
      File dims = new File(src, "dimensions/minecraft");
      File overworld = firstExisting(new File(dims, "overworld"), new File(src, "region").isDirectory() ? src : null);
      File nether = firstExisting(new File(dims, "the_nether"), new File(src, "DIM-1"));
      File end = firstExisting(new File(dims, "the_end"), new File(src, "DIM1"));
      File levelDat = new File(src, "level.dat");
      if (overworld == null && nether == null && end == null && !levelDat.exists()) {
         out.add(name + ": Kein Welt-Ordner (weder level.dat noch region/DIM-1/dimensions gefunden).");
         return;
      }
      int k = kind(name);
      String base = baseOf(name);
      boolean ok = false;
      if (k == 0) {
         if (overworld != null || levelDat.exists()) {
            ok |= place(name, Environment.NORMAL, overworld != null ? overworld : src, levelDat, out);
         }
         // Nether/End aus DIM-1 / DIM1, falls nicht schon eigene Ordner dafuer existieren
         if (nether != null && !new File(dir, name + "_nether").isDirectory()) {
            ok |= place(name + "_nether", Environment.NETHER, nether, levelDat, out);
         }
         if (end != null && !new File(dir, name + "_the_end").isDirectory() && !new File(dir, name + "_end").isDirectory()) {
            ok |= place(name + "_the_end", Environment.THE_END, end, levelDat, out);
         }
      } else if (k == 1) {
         File data = nether != null ? nether : overworld;
         ok |= data != null && place(name, Environment.NETHER, data, levelDat, out);
      } else {
         File data = end != null ? end : overworld;
         ok |= data != null && place(name, Environment.THE_END, data, levelDat, out);
      }
      if (ok) {
         done.mkdirs();
         File target = new File(done, name);
         if (target.exists()) target = new File(done, name + "_" + System.currentTimeMillis());
         Files.move(src.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      if (k != 0) {
         World b = Bukkit.getWorld(base);
         World w = Bukkit.getWorld(name);
         if (b != null && w != null) {
            pl.worlds().linkDimension(b, k == 1 ? "nether" : "end", w);
            out.add(name + ": gehoert jetzt zu " + base + " (gleicher Chat/Inventar).");
         } else if (w != null) {
            out.add(name + ": Hauptwelt '" + base + "' ist noch nicht geladen - die Verknuepfung passiert automatisch am Namen.");
         }
      }
   }

   /** Legt die Daten an die richtige Stelle und registriert die Welt. */
   private boolean place(String worldName, Environment env, File data, File levelDat, List<String> out) throws IOException {
      if (Bukkit.getWorld(worldName) != null || pl.worlds().isConfigured(worldName) && Bukkit.getWorld(worldName) != null) {
         out.add(worldName + ": Es gibt schon eine geladene Welt mit diesem Namen - uebersprungen.");
         return false;
      }
      File root = worldsRoot();
      File target = new File(root, worldName);
      if (target.exists()) {
         out.add(worldName + ": Zielordner " + target.getPath() + " existiert schon - uebersprungen (erst loeschen/umbenennen).");
         return false;
      }
      if (newLayout()) {
         copyDir(data, target, true);
      } else {
         target.mkdirs();
         if (env == Environment.NORMAL) {
            copyDir(data, target, true);
         } else {
            copyDir(data, new File(target, env == Environment.NETHER ? "DIM-1" : "DIM1"), false);
         }
         if (levelDat.exists()) {
            Files.copy(levelDat.toPath(), new File(target, "level.dat").toPath(), StandardCopyOption.REPLACE_EXISTING);
         }
      }
      String err = pl.worlds().registerImported(worldName, env);
      if (err != null) {
         out.add(worldName + ": " + err);
         return false;
      }
      World w = Bukkit.getWorld(worldName);
      out.add(worldName + ": importiert (" + env.name().toLowerCase(Locale.ROOT) + ") -> " + (w != null ? w.getWorldFolder().getPath() : target.getPath()));
      return true;
   }

   private static void copyDir(File from, File to, boolean skipSpecial) throws IOException {
      Path src = from.toPath();
      try (Stream<Path> walk = Files.walk(src)) {
         for (Path p : (Iterable<Path>) walk::iterator) {
            Path rel = src.relativize(p);
            if (skipSpecial && rel.getNameCount() > 0 && SKIP.contains(rel.getName(0).toString())) continue;
            Path dest = to.toPath().resolve(rel.toString());
            if (Files.isDirectory(p)) {
               Files.createDirectories(dest);
            } else {
               Files.createDirectories(dest.getParent());
               Files.copy(p, dest, StandardCopyOption.REPLACE_EXISTING);
            }
         }
      }
   }
}
