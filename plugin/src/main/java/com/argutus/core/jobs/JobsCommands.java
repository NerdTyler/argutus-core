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

/**
 * /jobs text surface. Membership changes follow the 2026-11-28 model:
 * the initial selection is all-at-once and free (join/leave/swap until
 * the player confirms or starts earning); after that, one membership
 * change per Detroit day. The /jobs menu GUI renders the same rules.
 */
public class JobsCommands implements CommandExecutor, TabCompleter {

    private final JobsModule module;
    private final JobsMenus menus;

    public JobsCommands(JobsModule module, JobsMenus menus) {
        this.module = module;
        this.menus = menus;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) return status(sender);
        return switch (args[0].toLowerCase()) {
            case "join" -> changeJob(sender, args, true);
            case "leave" -> changeJob(sender, args, false);
            case "swap" -> swap(sender, args);
            case "confirm" -> confirm(sender);
            case "menu" -> menu(sender);
            case "stats" -> stats(sender);
            default -> {
                sender.sendMessage(Component.text(
                        "Usage: /jobs [menu | join <job> | leave <job> | swap <old> <new> | confirm | stats]",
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
            if (JobBook.inInitialSelection(data)) {
                tell(player, NamedTextColor.GOLD, "You have no jobs yet. Pick up to " + module.maxJobs()
                        + " all at once - /jobs menu, or /jobs join <job> for each.");
            } else {
                tell(player, NamedTextColor.GOLD, "You have no jobs. Join one with /jobs join <job>.");
            }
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
        if (JobBook.inInitialSelection(data)) {
            tell(player, NamedTextColor.GRAY, "Initial selection: changes are free until you "
                    + "/jobs confirm or start earning.");
        } else if (JobBook.swapAvailable(data, module.today())) {
            tell(player, NamedTextColor.GRAY, "Today's swap is still available (one job change per day).");
        } else {
            tell(player, NamedTextColor.GRAY, "You've used today's swap; next swap after midnight.");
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
        Job job = parseJob(player, args[1]);
        if (job == null) return true;
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        boolean wasInitial = JobBook.inInitialSelection(data);
        JobBook.ChangeResult result = joining
                ? module.book().join(player.getUniqueId(), job, module.today(), module.maxJobs())
                : module.book().leave(player.getUniqueId(), job, module.today());
        switch (result) {
            case OK -> {
                module.saveAll();
                tell(player, NamedTextColor.GREEN, (joining ? "Joined " : "Left ") + job.displayName() + "."
                        + (data.jobs().isEmpty() ? "" : " Payout is now x"
                        + String.format("%.2f", module.multiplierFor(data.jobs().size())) + "."));
                if (wasInitial) {
                    tell(player, NamedTextColor.GRAY, "Initial selection: changes stay free until you "
                            + "/jobs confirm or start earning.");
                } else {
                    tell(player, NamedTextColor.GRAY, "That's today's swap used - next swap after midnight.");
                }
            }
            case ALREADY_MEMBER -> tell(player, NamedTextColor.RED,
                    "You already have the " + job.displayName() + " job.");
            case NOT_MEMBER -> tell(player, NamedTextColor.RED,
                    "You do not have the " + job.displayName() + " job.");
            case MAX_JOBS -> tell(player, NamedTextColor.RED,
                    "Only " + module.maxJobs() + " jobs per person. Swap one out first: /jobs swap <old> <new>.");
            case SWAP_USED -> tell(player, NamedTextColor.RED,
                    "You've used today's swap; next swap after midnight.");
        }
        return true;
    }

    // ------------------------------------------------------------------ swap

    private boolean swap(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        if (args.length < 3) {
            tell(player, NamedTextColor.RED, "Usage: /jobs swap <old job> <new job>");
            return true;
        }
        Job oldJob = parseJob(player, args[1]);
        if (oldJob == null) return true;
        Job newJob = parseJob(player, args[2]);
        if (newJob == null) return true;
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        boolean wasInitial = JobBook.inInitialSelection(data);
        JobBook.ChangeResult result = module.book().swap(
                player.getUniqueId(), oldJob, newJob, module.today());
        switch (result) {
            case OK -> {
                module.saveAll();
                tell(player, NamedTextColor.GREEN, "Swapped " + oldJob.displayName()
                        + " for " + newJob.displayName() + "."
                        + (data.jobs().isEmpty() ? "" : " Payout is now x"
                        + String.format("%.2f", module.multiplierFor(data.jobs().size())) + "."));
                tell(player, NamedTextColor.GRAY, wasInitial
                        ? "Initial selection: changes stay free until you /jobs confirm or start earning."
                        : "That's today's swap used - next swap after midnight.");
            }
            case NOT_MEMBER -> tell(player, NamedTextColor.RED,
                    "You do not have the " + oldJob.displayName() + " job to swap out.");
            case ALREADY_MEMBER -> tell(player, NamedTextColor.RED,
                    "You already have the " + newJob.displayName() + " job.");
            case MAX_JOBS -> tell(player, NamedTextColor.RED,
                    "Only " + module.maxJobs() + " jobs per person.");
            case SWAP_USED -> tell(player, NamedTextColor.RED,
                    "You've used today's swap; next swap after midnight.");
        }
        return true;
    }

    // --------------------------------------------------------------- confirm

    private boolean confirm(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        boolean closed = module.book().confirmSelection(player.getUniqueId());
        if (closed) {
            module.saveAll();
            JobBook.PlayerData data = module.book().data(player.getUniqueId());
            List<String> names = new ArrayList<>();
            for (Job job : data.jobs()) names.add(job.displayName());
            tell(player, NamedTextColor.GREEN, "Jobs chosen: "
                    + (names.isEmpty() ? "none" : String.join(", ", names))
                    + ". One swap per day from here - the day resets at midnight.");
        } else {
            tell(player, NamedTextColor.GRAY,
                    "Your job set is already locked in. One swap per day; it resets at midnight.");
        }
        return true;
    }

    // ------------------------------------------------------------------ menu

    private boolean menu(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        menus.open(player);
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

    private Job parseJob(Player player, String name) {
        Job job = Job.byId(name).orElse(null);
        if (job == null) {
            tell(player, NamedTextColor.RED, "No job named '" + name
                    + "'. Jobs: miner, woodcutter, digger, farmer, fisher, hunter.");
        }
        return job;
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
            options.addAll(List.of("menu", "join", "leave", "swap", "confirm", "stats"));
        } else if (sender instanceof Player player) {
            JobBook.PlayerData data = module.book().data(player.getUniqueId());
            if (args.length == 2) {
                if (args[0].equalsIgnoreCase("join")) {
                    for (Job job : Job.values()) {
                        if (!data.jobs().contains(job)) options.add(job.id());
                    }
                } else if (args[0].equalsIgnoreCase("leave") || args[0].equalsIgnoreCase("swap")) {
                    for (Job job : data.jobs()) options.add(job.id());
                }
            } else if (args.length == 3 && args[0].equalsIgnoreCase("swap")) {
                for (Job job : Job.values()) {
                    if (!data.jobs().contains(job)) options.add(job.id());
                }
            }
        }
        String prefix = args[args.length - 1].toLowerCase();
        options.removeIf(option -> !option.toLowerCase().startsWith(prefix));
        return options;
    }
}
