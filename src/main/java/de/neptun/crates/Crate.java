package de.neptun.crates;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** One crate: where it is, how it looks and what it gives. */
public class Crate {

    public static class Reward {
        public final ItemStack item;
        public int weight;

        public Reward(ItemStack item, int weight) {
            this.item = item;
            this.weight = weight;
        }
    }

    public final String id;
    public String name;
    public boolean enabled = true;
    public boolean placed;
    public String world = "";
    public int x, y, z;
    public String particle = "END_ROD";
    public String shape = "RING";
    public String animation = "ROULETTE";
    public final List<Reward> rewards = new ArrayList<>();

    public Crate(String id) {
        this.id = id;
        this.name = id;
    }

    public int totalWeight() {
        int total = 0;
        for (Reward r : rewards) {
            total += r.weight;
        }
        return total;
    }
}
