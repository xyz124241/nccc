package de.neptun.crates;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import de.neptun.core.Module;
import de.neptun.core.NeptunCore;

public class NeptunCrates extends Module {
   public NeptunCrates(NeptunCore host) {
      super(host, "crates");
   }

   @Override
   public String[] commands() {
      return new String[]{"ncrates"};
   }

   @Override
   public String legacyFolder() {
      return "NeptunCrates";
   }


    private Prompts prompts;
    private Crates crates;
    private Menus menus;

    @Override
    public void onEnable() {
        prompts = new Prompts(this);
        crates = new Crates(this);
        menus = new Menus(this);
        getServer().getPluginManager().registerEvents(new GuiListener(), this.host());
        getServer().getPluginManager().registerEvents(prompts, this.host());
        getServer().getPluginManager().registerEvents(crates, this.host());
        crates.start();
    }

    public Prompts prompts() {
        return prompts;
    }

    public Crates crates() {
        return crates;
    }

    public Menus menus() {
        return menus;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            crates.load();
            sender.sendMessage(Gui.gray("Crates reloaded."));
            return true;
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("key")) {
            Player target = Bukkit.getPlayerExact(args[1]);
            Crate c = crates.all().get(args[2].toLowerCase());
            if (target == null || c == null) {
                sender.sendMessage(Gui.gray("Usage: /ncrates key <player> <crate> [amount]"));
                return true;
            }
            int amount = 1;
            if (args.length > 3) {
                try {
                    amount = Math.max(1, Math.min(64, Integer.parseInt(args[3])));
                } catch (NumberFormatException ex) {
                    amount = 1;
                }
            }
            target.getInventory().addItem(crates.makeKey(c, amount));
            sender.sendMessage(Gui.gray("Gave " + amount + " key(s) to " + target.getName() + "."));
            return true;
        }
        if (sender instanceof Player p) {
            menus.openList(p);
        } else {
            sender.sendMessage(Gui.gray("Console: /ncrates key <player> <crate> [amount] or /ncrates reload."));
        }
        return true;
    }
}
