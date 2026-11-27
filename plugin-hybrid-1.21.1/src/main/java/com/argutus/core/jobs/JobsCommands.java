package com.argutus.core.jobs;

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

public class JobsCommands implements CommandExecutor, TabCompleter {

    private final JobsModule module;

    public JobsCommands(JobsModule module) {
        this.module = module;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) return status(sender);
        return switch (args[0].toLowerCase()) {
            case "join" -> changeJob(sender, args, true);
            case "leave" -> changeJob(sender, args, false);
            case "stats" -> stats(sender);
            default -> {
                sender.sendMessage(Component.text("Usage: /jobs [join <job> | leave <job> | stats]",
                        NamedTextColor.RED));
                yield true;
            }
        };
    }

    // ---------------------------------------------------------------- status

    private boolean status(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        JobBook.rollover(data, module.today());

        if (data.jobs().isEmpty()) {
            tell(player, NamedTextColor.GOLD, "You have no jobs yet. Join one with /jobs join <job>.");
            tell(player, NamedTextColor.GRAY, "Jobs: miner, woodcutter, digger, farmer, fisher, hunter. "
                    + "More jobs joined = lower payout rate on each (see /core help).");
        } else {
            List<String> names = new ArrayList<>();
            for (Job job : data.jobs()) names.add(job.displayName());
            double multiplier = module.multiplierFor(data.jobs().size());
            tell(player, NamedTextColor.GOLD, "Your jobs (" + data.jobs().size() + "/" + module.maxJobs()
                    + "): " + String.join(", ", names)
                    + " - payout x" + String.format("%.2f", multiplier));
        }
        tell(player, NamedTextColor.GRAY, "Today: " + module.formatMoney(data.earnedToday())
                + " of " + module.formatMoney(module.dailyCap()) + " cap"
                + (data.pending() > 0 ? " (" + module.formatMoney(data.pending()) + " settling)" : ""));
        List<String> banked = new ArrayList<>();
        for (Map.Entry<String, Double> entry : data.bankedXp().entrySet()) {
            if (entry.getValue() > 0) {
                banked.add(capitalize(entry.getKey()) + " " + JobsModule.trimNumber(entry.getValue()));
            }
        }
        if (!banked.isEmpty()) {
            tell(player, NamedTextColor.AQUA, "Banked XP (past the cap): " + String.join(", ", banked));
        }
        long remaining = JobBook.cooldownRemainingMillis(data, System.currentTimeMillis(), module.cooldownMillis());
        if (remaining > 0) {
            tell(player, NamedTextColor.GRAY, "Next job change available in " + formatDuration(remaining) + ".");
        }
        return true;
    }

    // ------------------------------------------------------------ join/leave

    private boolean changeJob(CommandSender sender, String[] args, boolean joining) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        if (args.length < 2) {
            tell(player, NamedTextColor.RED, "Usage: /jobs " + (joining ? "join" : "leave") + " <job>");
            return true;
        }
        Job job = Job.byId(args[1]).orElse(null);
        if (job == null) {
            tell(player, NamedTextColor.RED, "No job named '" + args[1]
                    + "'. Jobs: miner, woodcutter, digger, farmer, fisher, hunter.");
            return true;
        }
        long now = System.currentTimeMillis();
        JobBook.ChangeResult result = joining
                ? module.book().join(player.getUniqueId(), job, now, module.maxJobs(), module.cooldownMillis())
                : module.book().leave(player.getUniqueId(), job, now, module.cooldownMillis());
        switch (result) {
            case OK -> {
                module.saveAll();
                JobBook.PlayerData data = module.book().data(player.getUniqueId());
                tell(player, NamedTextColor.GREEN, (joining ? "Joined " : "Left ") + job.displayName() + "."
                        + (data.jobs().isEmpty() ? "" : " Payout is now x"
                        + String.format("%.2f", module.multiplierFor(data.jobs().size())) + "."));
            }
            case ALREADY_MEMBER -> tell(player, NamedTextColor.RED,
                    "You already have the " + job.displayName() + " job.");
            case NOT_MEMBER -> tell(player, NamedTextColor.RED,
                    "You do not have the " + job.displayName() + " job.");
            case MAX_JOBS -> tell(player, NamedTextColor.RED,
                    "You already have the maximum of " + module.maxJobs() + " jobs. Leave one first.");
            case ON_COOLDOWN -> {
                long remaining = JobBook.cooldownRemainingMillis(
                        module.book().data(player.getUniqueId()), now, module.cooldownMillis());
                tell(player, NamedTextColor.RED, "Job changes are on cooldown - "
                        + formatDuration(remaining) + " remaining.");
            }
        }
        return true;
    }

    // ----------------------------------------------------------------- stats

    private boolean stats(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        tell(player, NamedTextColor.GOLD, "Job stats (lifetime):");
        boolean any = false;
        for (Job job : Job.values()) {
            long actions = data.lifetimeActions().getOrDefault(job, 0L);
            double earnings = data.lifetimeEarnings().getOrDefault(job, 0.0);
            if (actions == 0 && earnings == 0) continue;
            any = true;
            tell(player, NamedTextColor.GRAY, "  " + job.displayName() + ": " + actions
                    + " actions, " + module.formatMoney(earnings) + " earned");
        }
        if (!any) {
            tell(player, NamedTextColor.GRAY, "  Nothing yet - join a job and get to work.");
        }
        return true;
    }

    // --------------------------------------------------------------- helpers

    static String formatDuration(long millis) {
        long seconds = Math.max(1, millis / 1000);
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        if (hours > 0) return hours + "h " + minutes + "m";
        if (minutes > 0) return minutes + "m " + secs + "s";
        return secs + "s";
    }

    private String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private Player asPlayer(CommandSender sender) {
        if (sender instanceof Player player) return player;
        sender.sendMessage(Component.text("That command is for players only.", NamedTextColor.RED));
        return null;
    }

    private void tell(Player player, NamedTextColor color, String message) {
        player.sendMessage(Component.text(message, color));
    }

    // ---------------------------------------------------------- tab complete

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("join", "leave", "stats"));
        } else if (args.length == 2 && sender instanceof Player player) {
            JobBook.PlayerData data = module.book().data(player.getUniqueId());
            if (args[0].equalsIgnoreCase("join")) {
                for (Job job : Job.values()) {
                    if (!data.jobs().contains(job)) options.add(job.id());
                }
            } else if (args[0].equalsIgnoreCase("leave")) {
                for (Job job : data.jobs()) options.add(job.id());
            }
        }
        String prefix = args[args.length - 1].toLowerCase();
        options.removeIf(option -> !option.toLowerCase().startsWith(prefix));
        return options;
    }
}
