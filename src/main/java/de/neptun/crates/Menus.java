package de.neptun.crates;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** All crate menus. */
public class Menus {

    private static final int PER_PAGE = 45;

    private final NeptunCrates plugin;

    public Menus(NeptunCrates plugin) {
        this.plugin = plugin;
    }

    private static String cycle(String[] opts, String cur, boolean back) {
        int i = 0;
        for (int n = 0; n < opts.length; n++) {
            if (opts[n].equals(cur)) {
                i = n;
            }
        }
        i = (i + (back ? opts.length - 1 : 1)) % opts.length;
        return opts[i];
    }

    private static String nice(String s) {
        return s.charAt(0) + s.substring(1).toLowerCase();
    }

    // ---------------------------------------------------------------- list

    public void openList(Player p) {
        Gui g = new Gui(6, "Crates");
        int slot = 0;
        for (Crate c : plugin.crates().all().values()) {
            if (slot >= PER_PAGE) {
                break;
            }
            g.set(slot++, Gui.item(Material.CHEST, c.name,
                    "Rewards: " + c.rewards.size(),
                    c.placed ? "Placed in " + c.world : "Not placed yet",
                    c.enabled ? "Turned on" : "Turned off",
                    "Click to edit"), e -> openCrate(p, c));
        }
        g.set(49, Gui.item(Material.EMERALD, "New crate"), e ->
                plugin.prompts().ask(p, "Type a name for the crate", name -> {
                    if (name != null) {
                        Crate c = plugin.crates().create(name);
                        if (c == null) {
                            p.sendMessage(Gui.gray("That name is empty or already used."));
                        } else {
                            openCrate(p, c);
                            return;
                        }
                    }
                    openList(p);
                }));
        g.set(53, Gui.item(Material.BARRIER, "Close"), e -> p.closeInventory());
        g.open(p);
    }

    // ---------------------------------------------------------------- one crate

    public void openCrate(Player p, Crate c) {
        Gui g = new Gui(4, "Crate: " + c.name);
        g.set(10, Gui.toggle(c.enabled, "Crate", "Turn the whole crate on or off"), e -> {
            c.enabled = !c.enabled;
            plugin.crates().save();
            openCrate(p, c);
        });
        g.set(11, Gui.item(Material.BLAZE_POWDER, "Particle: " + c.particle,
                "Click to choose from the list"), e -> openParticles(p, c, 0));
        g.set(12, Gui.item(Material.NAUTILUS_SHELL, "Shape: " + nice(c.shape),
                "Left click next, right click back"), e -> {
            c.shape = cycle(Crates.SHAPES, c.shape, e.isRightClick());
            plugin.crates().save();
            openCrate(p, c);
        });
        g.set(13, Gui.item(Material.FIREWORK_ROCKET, "Opening: " + nice(c.animation),
                "Instant, Roulette or Spark", "Left click next, right click back"), e -> {
            c.animation = cycle(Crates.ANIMATIONS, c.animation, e.isRightClick());
            plugin.crates().save();
            openCrate(p, c);
        });
        g.set(14, Gui.item(Material.GRASS_BLOCK, c.placed ? "Move the crate block" : "Set the crate block",
                c.placed ? "Now at " + c.world + " " + c.x + ", " + c.y + ", " + c.z : "Not placed yet",
                "Then right-click any block"), e -> plugin.crates().startPlacing(p, c));
        g.set(19, Gui.item(Material.DIAMOND, "Rewards (" + c.rewards.size() + ")", "Add and edit the items"),
                e -> openRewards(p, c));
        g.set(20, Gui.item(Material.TRIPWIRE_HOOK, "Get keys", "Click: 1 key", "Shift-click: 16 keys"), e -> {
            p.getInventory().addItem(plugin.crates().makeKey(c, e.isShiftClick() ? 16 : 1));
            p.sendMessage(Gui.gray("Key given."));
        });
        g.set(21, Gui.item(Material.ENDER_EYE, "Preview the rewards"), e -> openPreview(p, c));
        g.set(25, Gui.item(Material.TNT, "Delete crate", "Shift-click to delete"), e -> {
            if (!e.isShiftClick()) {
                p.sendMessage(Gui.gray("Shift-click to delete."));
                return;
            }
            plugin.crates().delete(c);
            openList(p);
        });
        g.set(31, Gui.item(Material.OAK_DOOR, "Back"), e -> openList(p));
        g.open(p);
    }

    // ---------------------------------------------------------------- particles

    private void openParticles(Player p, Crate c, int page) {
        List<String> all = plugin.crates().particleNames();
        int maxPage = Math.max(0, (all.size() - 1) / PER_PAGE);
        int pg = Math.max(0, Math.min(page, maxPage));
        Gui g = new Gui(6, "Particle: " + c.name);
        for (int i = 0; i < PER_PAGE && pg * PER_PAGE + i < all.size(); i++) {
            String name = all.get(pg * PER_PAGE + i);
            boolean on = name.equals(c.particle);
            g.set(i, Gui.item(on ? Material.LIME_DYE : Material.BLAZE_POWDER, name,
                    on ? "Selected" : "Click to select"), e -> {
                c.particle = name;
                plugin.crates().save();
                openCrate(p, c);
            });
        }
        if (pg > 0) {
            g.set(45, Gui.item(Material.ARROW, "Previous page"), e -> openParticles(p, c, pg - 1));
        }
        g.set(49, Gui.item(Material.OAK_DOOR, "Back"), e -> openCrate(p, c));
        if (pg < maxPage) {
            g.set(53, Gui.item(Material.ARROW, "Next page"), e -> openParticles(p, c, pg + 1));
        }
        g.open(p);
    }

    // ---------------------------------------------------------------- rewards

    private ItemStack withLore(ItemStack base, String... lines) {
        ItemStack it = base.clone();
        ItemMeta m = it.getItemMeta();
        if (m == null) {
            return it;
        }
        List<Component> lore = m.hasLore() && m.lore() != null ? new ArrayList<>(m.lore()) : new ArrayList<>();
        for (String l : lines) {
            lore.add(Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    private String chance(Crate c, Crate.Reward r) {
        int total = Math.max(1, c.totalWeight());
        return String.format("Weight %d (%.1f%%)", r.weight, r.weight * 100.0 / total);
    }

    private void openRewards(Player p, Crate c) {
        Gui g = new Gui(6, "Rewards: " + c.name);
        int slot = 0;
        for (Crate.Reward r : new ArrayList<>(c.rewards)) {
            if (slot >= PER_PAGE) {
                break;
            }
            g.set(slot++, withLore(r.item, chance(c, r), "Left click +1, right click -1",
                    "Shift-click: remove"), e -> {
                if (e.isShiftClick()) {
                    c.rewards.remove(r);
                } else if (e.isLeftClick()) {
                    r.weight = Math.min(1000, r.weight + 1);
                } else if (e.isRightClick()) {
                    r.weight = Math.max(1, r.weight - 1);
                }
                plugin.crates().save();
                openRewards(p, c);
            });
        }
        g.set(45, Gui.item(Material.OAK_DOOR, "Back"), e -> openCrate(p, c));
        g.set(49, Gui.item(Material.EMERALD, "Add the item in your hand",
                "A copy is added, you keep your item"), e -> {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) {
                p.sendMessage(Gui.gray("Hold the item you want to add."));
                return;
            }
            c.rewards.add(new Crate.Reward(hand.clone(), 1));
            plugin.crates().save();
            openRewards(p, c);
        });
        g.open(p);
    }

    /** Everybody can look at this (left-click on the crate). */
    public void openPreview(Player p, Crate c) {
        Gui g = new Gui(6, c.name + " rewards");
        int slot = 0;
        for (Crate.Reward r : c.rewards) {
            if (slot >= PER_PAGE) {
                break;
            }
            g.set(slot++, withLore(r.item, chance(c, r)), null);
        }
        g.set(49, Gui.item(Material.BARRIER, "Close"), e -> p.closeInventory());
        g.open(p);
    }
}
