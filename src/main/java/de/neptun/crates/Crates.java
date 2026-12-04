package de.neptun.crates;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Storage, keys, idle particle shapes and the opening animations. */
public class Crates implements Listener {

    public static final String[] SHAPES = {"RING", "HELIX", "SPIRAL", "SPHERE", "VORTEX", "PULSE", "RAIN"};
    public static final String[] ANIMATIONS = {"INSTANT", "ROULETTE", "SPARK"};

    /** Particles without extra data. Names that do not exist on this server version are skipped. */
    private static final String[] PARTICLE_CANDIDATES = {
            "END_ROD", "FLAME", "SOUL_FIRE_FLAME", "SOUL", "HEART", "NOTE", "CRIT", "ENCHANTED_HIT", "ENCHANT",
            "PORTAL", "REVERSE_PORTAL", "CLOUD", "SNOWFLAKE", "ELECTRIC_SPARK", "TOTEM_OF_UNDYING",
            "HAPPY_VILLAGER", "ANGRY_VILLAGER", "FIREWORK", "WITCH", "LAVA", "GLOW", "WAX_ON", "SCRAPE",
            "CHERRY_LEAVES", "SPORE_BLOSSOM_AIR", "WHITE_ASH", "SMALL_FLAME", "DRIPPING_OBSIDIAN_TEAR",
            "FALLING_NECTAR", "SCULK_SOUL"
    };

    private final NeptunCrates plugin;
    private final File file;
    private final NamespacedKey keyId;
    private final Map<String, Crate> crates = new LinkedHashMap<>();
    private final List<String> particles = new ArrayList<>();
    private final Map<UUID, String> placing = new HashMap<>();
    private final Set<UUID> busy = new HashSet<>();
    private int tick;

    public Crates(NeptunCrates plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "crates.yml");
        this.keyId = new NamespacedKey(plugin.host(), "crate-key");
        for (String n : PARTICLE_CANDIDATES) {
            if (particle(n) != null) {
                particles.add(n);
            }
        }
        load();
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin.host(), this::effects, 20L, 2L);
    }

    public Map<String, Crate> all() {
        return crates;
    }

    public List<String> particleNames() {
        return particles;
    }

    private static Particle particle(String name) {
        try {
            return Particle.valueOf(name);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    // ---------------------------------------------------------------- storage

    public void load() {
        crates.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("crates");
        if (sec == null) {
            return;
        }
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) {
                continue;
            }
            Crate c = new Crate(id);
            c.name = s.getString("name", id);
            c.enabled = s.getBoolean("enabled", true);
            c.placed = s.getBoolean("placed", false);
            c.world = s.getString("world", "");
            c.x = s.getInt("x");
            c.y = s.getInt("y");
            c.z = s.getInt("z");
            c.particle = s.getString("particle", "END_ROD");
            c.shape = s.getString("shape", "RING");
            c.animation = s.getString("animation", "ROULETTE");
            ConfigurationSection rs = s.getConfigurationSection("rewards");
            if (rs != null) {
                for (String k : rs.getKeys(false)) {
                    ConfigurationSection r = rs.getConfigurationSection(k);
                    if (r == null) {
                        continue;
                    }
                    ItemStack it = r.getItemStack("item");
                    if (it != null) {
                        c.rewards.add(new Crate.Reward(it, Math.max(1, r.getInt("weight", 1))));
                    }
                }
            }
            crates.put(id, c);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Crate c : crates.values()) {
            String b = "crates." + c.id + ".";
            y.set(b + "name", c.name);
            y.set(b + "enabled", c.enabled);
            y.set(b + "placed", c.placed);
            y.set(b + "world", c.world);
            y.set(b + "x", c.x);
            y.set(b + "y", c.y);
            y.set(b + "z", c.z);
            y.set(b + "particle", c.particle);
            y.set(b + "shape", c.shape);
            y.set(b + "animation", c.animation);
            for (int i = 0; i < c.rewards.size(); i++) {
                y.set(b + "rewards." + i + ".item", c.rewards.get(i).item);
                y.set(b + "rewards." + i + ".weight", c.rewards.get(i).weight);
            }
        }
        try {
            file.getParentFile().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save crates.yml: " + ex.getMessage());
        }
    }

    public Crate create(String rawName) {
        String id = rawName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        if (id.isEmpty() || crates.containsKey(id)) {
            return null;
        }
        Crate c = new Crate(id);
        crates.put(id, c);
        save();
        return c;
    }

    public void delete(Crate c) {
        crates.remove(c.id);
        save();
    }

    public void startPlacing(Player p, Crate c) {
        placing.put(p.getUniqueId(), c.id);
        p.closeInventory();
        p.sendMessage(Gui.gray("Right-click the block that should become the crate."));
    }

    private Crate crateAt(Block b) {
        for (Crate c : crates.values()) {
            if (c.placed && c.x == b.getX() && c.y == b.getY() && c.z == b.getZ()
                    && c.world.equals(b.getWorld().getName())) {
                return c;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- keys

    public ItemStack makeKey(Crate c, int amount) {
        ItemStack k = new ItemStack(Material.TRIPWIRE_HOOK, amount);
        ItemMeta m = k.getItemMeta();
        m.displayName(Component.text(c.name + " key", NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(Component.text("Right-click the crate to open it", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        m.getPersistentDataContainer().set(keyId, PersistentDataType.STRING, c.id);
        k.setItemMeta(m);
        return k;
    }

    private boolean isKey(ItemStack it, String id) {
        if (it == null || !it.hasItemMeta()) {
            return false;
        }
        return id.equals(it.getItemMeta().getPersistentDataContainer().get(keyId, PersistentDataType.STRING));
    }

    // ---------------------------------------------------------------- idle effects

    private Location center(Crate c) {
        World w = Bukkit.getWorld(c.world);
        return w == null ? null : new Location(w, c.x + 0.5, c.y + 0.5, c.z + 0.5);
    }

    private void effects() {
        tick++;
        for (Crate c : crates.values()) {
            if (!c.enabled || !c.placed) {
                continue;
            }
            Location base = center(c);
            Particle p = particle(c.particle);
            if (base == null || p == null || !playerNear(base)) {
                continue;
            }
            shape(c.shape, p, base, tick);
        }
    }

    private static boolean playerNear(Location base) {
        for (Player pl : base.getWorld().getPlayers()) {
            if (pl.getLocation().distanceSquared(base) < 1600) {
                return true;
            }
        }
        return false;
    }

    private static void spawn(Particle p, Location l) {
        try {
            l.getWorld().spawnParticle(p, l, 1, 0, 0, 0, 0);
        } catch (IllegalArgumentException ignored) {
            // particle needs extra data on this version
        }
    }

    /** Draws one frame of a shape around the crate. Also used for the preview and the SPARK animation. */
    public static void shape(String shape, Particle p, Location base, int t) {
        double a = t * 0.25;
        switch (shape) {
            case "HELIX" -> {
                double y = (t % 40) / 40.0 * 2.0;
                for (int s = 0; s < 2; s++) {
                    double ang = a + s * Math.PI;
                    spawn(p, base.clone().add(Math.cos(ang) * 0.9, y, Math.sin(ang) * 0.9));
                }
            }
            case "SPIRAL" -> {
                for (int i = 0; i < 16; i++) {
                    double y = i * 0.12;
                    double ang = a + i * 0.5;
                    double r = 0.3 + y * 0.4;
                    spawn(p, base.clone().add(Math.cos(ang) * r, y, Math.sin(ang) * r));
                }
            }
            case "SPHERE" -> {
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (int i = 0; i < 6; i++) {
                    double u = rnd.nextDouble() * Math.PI * 2;
                    double v = Math.acos(2 * rnd.nextDouble() - 1);
                    spawn(p, base.clone().add(Math.sin(v) * Math.cos(u) * 1.3, Math.cos(v) * 1.3,
                            Math.sin(v) * Math.sin(u) * 1.3));
                }
            }
            case "VORTEX" -> {
                for (int i = 0; i < 10; i++) {
                    double y = i * 0.2;
                    double ang = -a * 2 + i * 0.8;
                    double r = 0.2 + y * 0.5;
                    spawn(p, base.clone().add(Math.cos(ang) * r, y, Math.sin(ang) * r));
                }
            }
            case "PULSE" -> {
                double r = 0.3 + (t % 30) / 30.0 * 2.0;
                for (int i = 0; i < 16; i++) {
                    double ang = i * Math.PI * 2 / 16;
                    spawn(p, base.clone().add(Math.cos(ang) * r, 0.1, Math.sin(ang) * r));
                }
            }
            case "RAIN" -> {
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (int i = 0; i < 4; i++) {
                    spawn(p, base.clone().add(rnd.nextDouble(-1.2, 1.2), rnd.nextDouble(0.2, 2.5),
                            rnd.nextDouble(-1.2, 1.2)));
                }
            }
            default -> {
                for (int i = 0; i < 12; i++) {
                    double ang = a + i * Math.PI * 2 / 12;
                    spawn(p, base.clone().add(Math.cos(ang) * 1.2, 0.2, Math.sin(ang) * 1.2));
                }
            }
        }
    }

    // ---------------------------------------------------------------- events

    @EventHandler(priority = EventPriority.NORMAL)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) {
            return;
        }
        Player p = e.getPlayer();
        Action action = e.getAction();

        String placingId = placing.get(p.getUniqueId());
        if (placingId != null && action == Action.RIGHT_CLICK_BLOCK) {
            placing.remove(p.getUniqueId());
            Crate c = crates.get(placingId);
            if (c != null) {
                Block b = e.getClickedBlock();
                c.placed = true;
                c.world = b.getWorld().getName();
                c.x = b.getX();
                c.y = b.getY();
                c.z = b.getZ();
                save();
                p.sendMessage(Gui.gray("Crate placed at " + c.x + ", " + c.y + ", " + c.z + "."));
                Bukkit.getScheduler().runTask(plugin.host(), () -> plugin.menus().openCrate(p, c));
            }
            e.setCancelled(true);
            return;
        }

        Crate c = crateAt(e.getClickedBlock());
        if (c == null) {
            return;
        }
        e.setCancelled(true);
        if (action == Action.LEFT_CLICK_BLOCK) {
            plugin.menus().openPreview(p, c);
        } else if (action == Action.RIGHT_CLICK_BLOCK) {
            open(p, c);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (crateAt(e.getBlock()) != null) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> crateAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> crateAt(b) != null);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        placing.remove(e.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- opening

    private Crate.Reward pick(Crate c) {
        int roll = ThreadLocalRandom.current().nextInt(c.totalWeight());
        for (Crate.Reward r : c.rewards) {
            roll -= r.weight;
            if (roll < 0) {
                return r;
            }
        }
        return c.rewards.get(c.rewards.size() - 1);
    }

    private void open(Player p, Crate c) {
        if (!c.enabled) {
            p.sendMessage(Gui.gray("This crate is turned off."));
            return;
        }
        if (busy.contains(p.getUniqueId())) {
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!isKey(hand, c.id)) {
            p.sendMessage(Gui.gray("You need a key for this crate."));
            return;
        }
        if (c.rewards.isEmpty()) {
            p.sendMessage(Gui.gray("This crate has no rewards yet."));
            return;
        }
        hand.setAmount(hand.getAmount() - 1);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
        busy.add(p.getUniqueId());
        Crate.Reward win = pick(c);
        switch (c.animation) {
            case "ROULETTE" -> roulette(p, c, win);
            case "SPARK" -> spark(p, c, win);
            default -> give(p, c, win);
        }
    }

    private static String describe(ItemStack it) {
        String n = it.hasItemMeta() && it.getItemMeta().hasDisplayName()
                ? PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName())
                : it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return it.getAmount() + "x " + n;
    }

    private void give(Player p, Crate c, Crate.Reward r) {
        busy.remove(p.getUniqueId());
        ItemStack it = r.item.clone();
        Location base = center(c);
        if (p.isOnline()) {
            for (ItemStack rest : p.getInventory().addItem(it).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), rest);
            }
            p.sendMessage(Gui.gray("You won: " + describe(it)));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        } else if (base != null) {
            base.getWorld().dropItemNaturally(base.clone().add(0, 1, 0), it);
        }
        Particle part = particle(c.particle);
        if (base != null && part != null) {
            try {
                base.getWorld().spawnParticle(part, base.clone().add(0, 1, 0), 30, 0.4, 0.4, 0.4, 0.05);
            } catch (IllegalArgumentException ignored) {
                // needs extra data
            }
        }
    }

    /** Items scroll through a window of 9 slots and stop on the reward in the middle. */
    private void roulette(Player p, Crate c, Crate.Reward win) {
        int n = 30;
        List<Crate.Reward> strip = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            strip.add(pick(c));
        }
        strip.set(n - 5, win);
        Gui g = new Gui(3, "Opening " + c.name);
        g.set(4, Gui.item(Material.HOPPER, " "), null);
        g.set(22, Gui.item(Material.HOPPER, " "), null);
        g.open(p);
        step(p, c, win, g, strip, 0);
    }

    private void step(Player p, Crate c, Crate.Reward win, Gui g, List<Crate.Reward> strip, int k) {
        for (int i = 0; i < 9; i++) {
            g.set(9 + i, strip.get(k + i).item.clone(), null);
        }
        if (p.isOnline()) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        }
        if (k >= strip.size() - 9) {
            Bukkit.getScheduler().runTaskLater(plugin.host(), () -> {
                give(p, c, win);
                if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() == g) {
                    p.closeInventory();
                }
            }, 20L);
            return;
        }
        long delay = 2 + k / 4;
        Bukkit.getScheduler().runTaskLater(plugin.host(), () -> step(p, c, win, g, strip, k + 1), delay);
    }

    /** Particles circle into the crate for 3 seconds, then the reward is given. */
    private void spark(Player p, Crate c, Crate.Reward win) {
        Location base = center(c);
        Particle part = particle(c.particle);
        if (base == null || part == null) {
            give(p, c, win);
            return;
        }
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t++;
                double r = Math.max(0.2, 1.6 - t * 0.045);
                for (int arm = 0; arm < 3; arm++) {
                    double ang = t * 0.5 + arm * Math.PI * 2 / 3;
                    spawn(part, base.clone().add(Math.cos(ang) * r, 0.2 + t * 0.03, Math.sin(ang) * r));
                }
                if (t >= 30) {
                    cancel();
                    give(p, c, win);
                }
            }
        }.runTaskTimer(plugin.host(), 0L, 2L);
    }
}
