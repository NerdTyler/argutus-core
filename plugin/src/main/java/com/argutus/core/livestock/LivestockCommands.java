package com.argutus.core.livestock;

import com.argutus.core.jobs.Job;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * /livestock - the text twin of the livestock GUI panel (Interface
 * Law: every view the panel shows, a command prints). Bare /livestock
 * opens the panel for a player (the /market habit); status, rates and
 * rules print the Herd, Rates and Rules views as text; gui opens the
 * panel explicitly. Rates and rules are public information and work
 * from console; the herd is per-player.
 */
public class LivestockCommands implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of("status", "rates", "rules", "gui");

    private final LivestockModule module;
    private final LivestockMenus menus;

    public LivestockCommands(LivestockModule module, LivestockMenus menus) {
        this.module = module;
        this.menus = menus;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            Player player = asPlayer(sender);
            if (player == null) return true;
            menus.open(player);
            return true;
        }
        return switch (args[0].toLowerCase()) {
            case "status" -> status(sender);
            case "rates" -> rates(sender);
            case "rules" -> rules(sender);
            case "gui" -> {
                Player player = asPlayer(sender);
                if (player != null) menus.open(player);
                yield true;
            }
            default -> {
                sender.sendMessage(Component.text(
                        "Usage: /livestock [status | rates | rules | gui]", NamedTextColor.RED));
                yield true;
            }
        };
    }

    // ----------------------------------------------------------------- views

    private boolean status(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        HerdBook herd = module.herdOf(player.getUniqueId());
        tell(player, NamedTextColor.GOLD, "Your herd (provenance animals in loaded land):");
        if (herd.isEmpty()) {
            tell(player, NamedTextColor.GRAY,
                    "  None yet. Breed two animals with their feed - their calf is tagged as yours.");
        } else {
            for (Map.Entry<String, HerdBook.SpeciesCount> entry : herd.species().entrySet()) {
                HerdBook.SpeciesCount count = entry.getValue();
                tell(player, NamedTextColor.GRAY, "  " + HerdBook.display(entry.getKey())
                        + ": " + count.adults() + " adult(s), " + count.young() + " young");
            }
            tell(player, NamedTextColor.GRAY,
                    "  Total: " + herd.totalAnimals() + " animal(s), " + herd.totalSpecies() + " species.");
        }
        boolean farmer = module.jobsModule() != null
                && module.jobsModule().book().data(player.getUniqueId()).jobs().contains(Job.FARMER);
        if (!farmer) {
            tell(player, NamedTextColor.YELLOW,
                    "You are not a Farmer - livestock XP still accrues, but money needs /jobs join farmer.");
        }
        tell(player, NamedTextColor.GRAY,
                "Counts cover loaded animals only; unloaded stock keeps its tags.");
        return true;
    }

    private boolean rates(CommandSender sender) {
        tell(sender, NamedTextColor.GOLD, "Livestock rates (Farmer job - daily cap and multiclass apply):");
        for (LivestockRates.Activity activity : LivestockRates.Activity.values()) {
            Map<String, Double> money = module.moneyRates().table(activity);
            if (money.isEmpty()) {
                tell(sender, NamedTextColor.GRAY, activity.displayName() + ": pays nothing");
                continue;
            }
            List<String> parts = new ArrayList<>();
            for (Map.Entry<String, Double> entry : money.entrySet()) {
                String label = entry.getKey().equals(LivestockRates.DEFAULT_KEY)
                        ? "other" : HerdBook.display(entry.getKey());
                double xp = module.xpRates().rate(activity, entry.getKey());
                parts.add(label + " " + module.formatMoney(entry.getValue())
                        + (xp > 0 ? " +" + trimNumber(xp) + " XP" : ""));
            }
            tell(sender, NamedTextColor.GRAY, activity.displayName() + ": " + String.join(", ", parts));
        }
        return true;
    }

    private boolean rules(CommandSender sender) {
        tell(sender, NamedTextColor.GOLD, "The provenance law:");
        for (String line : LivestockText.RULES_LINES) {
            tell(sender, NamedTextColor.GRAY, line);
        }
        return true;
    }

    // ---------------------------------------------------------------- helpers

    private Player asPlayer(CommandSender sender) {
        if (sender instanceof Player player) return player;
        sender.sendMessage(Component.text("That view is per-player - run it in game, "
                + "or use /livestock rates and /livestock rules from console.", NamedTextColor.RED));
        return null;
    }

    private void tell(CommandSender sender, NamedTextColor color, String text) {
        sender.sendMessage(Component.text(text, color));
    }

    private static String trimNumber(double value) {
        return value == Math.rint(value)
                ? Long.toString(Math.round(value))
                : String.format("%.2f", value);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase();
        List<String> options = new ArrayList<>();
        for (String sub : SUBCOMMANDS) {
            if (sub.startsWith(prefix)) options.add(sub);
        }
        return options;
    }
}
