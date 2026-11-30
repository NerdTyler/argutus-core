package com.argutus.core.essentials;

import com.argutus.core.ArgutusCore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class EssentialsCommands implements CommandExecutor, TabCompleter {

    private final ArgutusCore plugin;
    private final EssentialsModule module;

    public EssentialsCommands(ArgutusCore plugin, EssentialsModule module) {
        this.plugin = plugin;
        this.module = module;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return switch (command.getName().toLowerCase()) {
            case "sethome" -> setHome(sender, args);
            case "home" -> home(sender, args);
            case "delhome" -> delHome(sender, args);
            case "homes" -> homes(sender);
            case "tpa" -> tpa(sender, args);
            case "tpaccept" -> tpAccept(sender);
            case "tpdeny" -> tpDeny(sender);
            case "tpacancel" -> tpaCancel(sender);
            case "spawn" -> spawn(sender);
            case "setspawn" -> setSpawn(sender);
            case "warp" -> warp(sender, args);
            case "warps" -> warps(sender);
            case "setwarp" -> setWarp(sender, args);
            case "delwarp" -> delWarp(sender, args);
            case "back" -> back(sender);
            case "msg" -> msg(sender, args);
            case "r" -> reply(sender, args);
            case "afk" -> afk(sender);
            default -> false;
        };
    }

    // ----------------------------------------------------------------- homes

    private boolean setHome(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        // 1.7.12 (audit N1): a home name is one token. Extra tokens
        // are refused with the name rule, never silently dropped -
        // the text leg treats a multi-word name exactly as the GUI
        // sethome prompt now does.
        if (args.length > 1) {
            tell(player, NamedTextColor.RED,
                    "Home names are 1-16 characters: letters, digits, _ or -.");
            return true;
        }
        int limit = plugin.getConfig().getInt("essentials.home-limit", 3);
        HomeBook.SetResult result = module.homes().setHome(
                player.getUniqueId(), args.length > 0 ? args[0] : null,
                Locations.fromBukkit(player.getLocation()), limit);
        switch (result) {
            case ADDED, UPDATED -> {
                module.saveHomes();
                String name = Names.normalize(args.length > 0 ? args[0] : null);
                tell(player, NamedTextColor.GREEN,
                        (result == HomeBook.SetResult.ADDED ? "Home '" : "Home '") + name + "' "
                                + (result == HomeBook.SetResult.ADDED ? "set." : "updated."));
            }
            case LIMIT_REACHED -> tell(player, NamedTextColor.RED,
                    "You have reached your home limit (" + limit + "). Delete one with /delhome first.");
            case INVALID_NAME -> tell(player, NamedTextColor.RED,
                    "Home names are 1-16 characters: letters, digits, _ or -.");
        }
        return true;
    }

    private boolean home(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        String raw = args.length > 0 ? args[0] : null;
        Optional<LocationData> home = module.homes().getHome(player.getUniqueId(), raw);
        if (home.isEmpty()) {
            tell(player, NamedTextColor.RED, "No home named '" + Names.normalize(raw)
                    + "'. Set one with /sethome.");
            return true;
        }
        teleport(player, home.get(), "home '" + Names.normalize(raw) + "'");
        return true;
    }

    private boolean delHome(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        String raw = args.length > 0 ? args[0] : null;
        if (module.homes().removeHome(player.getUniqueId(), raw)) {
            module.saveHomes();
            tell(player, NamedTextColor.GREEN, "Home '" + Names.normalize(raw) + "' deleted.");
        } else {
            tell(player, NamedTextColor.RED, "No home named '" + Names.normalize(raw) + "'.");
        }
        return true;
    }

    private boolean homes(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        List<String> names = module.homes().homeNames(player.getUniqueId());
        if (names.isEmpty()) {
            tell(player, NamedTextColor.GRAY, "You have no homes yet. Set one with /sethome.");
        } else {
            tell(player, NamedTextColor.GOLD, "Your homes (" + names.size() + "): "
                    + String.join(", ", names));
        }
        return true;
    }

    // ------------------------------------------------------------------- tpa

    private boolean tpa(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        if (args.length < 1) {
            tell(player, NamedTextColor.RED, "Usage: /tpa <player>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            tell(player, NamedTextColor.RED, "Player '" + args[0] + "' is not online.");
            return true;
        }
        if (target.getUniqueId().equals(player.getUniqueId())) {
            tell(player, NamedTextColor.RED, "You cannot teleport to yourself.");
            return true;
        }
        int timeout = plugin.getConfig().getInt("essentials.tpa-timeout-seconds", 60);
        module.tpa().request(player.getUniqueId(), target.getUniqueId(), System.currentTimeMillis());
        // A request arriving while the target's hub is open appears
        // in it without a reopen (GUI-flow S10).
        if (module.menus() != null) module.menus().refreshHubIfOpen(target);
        tell(player, NamedTextColor.GREEN, "Teleport request sent to " + target.getName()
                + ". It expires in " + timeout + " seconds.");
        tell(target, NamedTextColor.GOLD, player.getName() + " wants to teleport to you.");
        tell(target, NamedTextColor.GRAY, "Type /tpaccept to accept or /tpdeny to deny ("
                + timeout + "s).");
        return true;
    }

    private boolean tpAccept(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        long timeoutMillis = plugin.getConfig().getLong("essentials.tpa-timeout-seconds", 60) * 1000L;
        Optional<TpaBook.Request> request = module.tpa().accept(
                player.getUniqueId(), System.currentTimeMillis(), timeoutMillis);
        if (request.isEmpty()) {
            tell(player, NamedTextColor.RED, "You have no pending teleport request (it may have expired).");
            return true;
        }
        Player requester = Bukkit.getPlayer(request.get().requester());
        if (requester == null) {
            tell(player, NamedTextColor.RED, "That player is no longer online.");
            return true;
        }
        tell(player, NamedTextColor.GREEN, "Accepted. " + requester.getName() + " is teleporting to you.");
        tell(requester, NamedTextColor.GREEN, player.getName() + " accepted your teleport request.");
        if (module.menus() != null) module.menus().refreshHubIfOpen(requester);
        requester.teleport(player.getLocation());
        return true;
    }

    private boolean tpDeny(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        long timeoutMillis = plugin.getConfig().getLong("essentials.tpa-timeout-seconds", 60) * 1000L;
        Optional<TpaBook.Request> pending = module.tpa().pendingFor(
                player.getUniqueId(), System.currentTimeMillis(), timeoutMillis);
        if (pending.isEmpty() || !module.tpa().deny(player.getUniqueId())) {
            tell(player, NamedTextColor.RED, "You have no pending teleport request.");
            return true;
        }
        tell(player, NamedTextColor.GRAY, "Teleport request denied.");
        Player requester = Bukkit.getPlayer(pending.get().requester());
        if (requester != null) {
            tell(requester, NamedTextColor.RED, player.getName() + " denied your teleport request.");
            if (module.menus() != null) module.menus().refreshHubIfOpen(requester);
        }
        return true;
    }

    private boolean tpaCancel(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        Optional<TpaBook.Request> outgoing = module.tpa().outgoing(
                player.getUniqueId(), System.currentTimeMillis(),
                plugin.getConfig().getLong("essentials.tpa-timeout-seconds", 60) * 1000L);
        if (module.tpa().cancel(player.getUniqueId())) {
            tell(player, NamedTextColor.GRAY, "Your teleport request was cancelled.");
            // The target's open hub loses its accept/deny tiles too.
            if (module.menus() != null && outgoing.isPresent()) {
                Player target = Bukkit.getPlayer(outgoing.get().target());
                if (target != null) module.menus().refreshHubIfOpen(target);
            }
        } else {
            tell(player, NamedTextColor.RED, "You have no outgoing teleport request.");
        }
        return true;
    }

    // ----------------------------------------------------------------- spawn

    private boolean spawn(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        LocationData stored = module.spawn();
        if (stored != null) {
            teleport(player, stored, "spawn");
        } else {
            player.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
            tell(player, NamedTextColor.GREEN, "Teleported to spawn.");
        }
        return true;
    }

    private boolean setSpawn(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        module.setSpawn(Locations.fromBukkit(player.getLocation()));
        tell(player, NamedTextColor.GREEN, "Spawn set to your current location.");
        return true;
    }

    // ----------------------------------------------------------------- warps

    private boolean warp(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        if (args.length < 1) {
            tell(player, NamedTextColor.RED, "Usage: /warp <name> (see /warps)");
            return true;
        }
        String name = Names.normalizeStrict(args[0]);
        LocationData warp = module.warps().get(name);
        if (warp == null) {
            tell(player, NamedTextColor.RED, "No warp named '" + name + "'. See /warps.");
            return true;
        }
        teleport(player, warp, "warp '" + name + "'");
        return true;
    }

    private boolean warps(CommandSender sender) {
        if (module.warps().isEmpty()) {
            sender.sendMessage(Component.text("No warps are set.", NamedTextColor.GRAY));
        } else {
            sender.sendMessage(Component.text("Warps: " + String.join(", ", module.warps().keySet()),
                    NamedTextColor.GOLD));
        }
        return true;
    }

    private boolean setWarp(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        if (args.length < 1) {
            tell(player, NamedTextColor.RED, "Usage: /setwarp <name>");
            return true;
        }
        String name = Names.normalizeStrict(args[0]);
        if (!Names.isValid(name)) {
            tell(player, NamedTextColor.RED, "Warp names are 1-16 characters: letters, digits, _ or -.");
            return true;
        }
        boolean existed = module.warps().containsKey(name);
        module.warps().put(name, Locations.fromBukkit(player.getLocation()));
        module.saveWarps();
        tell(player, NamedTextColor.GREEN, "Warp '" + name + "' " + (existed ? "updated." : "set."));
        return true;
    }

    private boolean delWarp(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        if (args.length < 1) {
            tell(player, NamedTextColor.RED, "Usage: /delwarp <name>");
            return true;
        }
        String name = Names.normalizeStrict(args[0]);
        if (module.warps().remove(name) != null) {
            module.saveWarps();
            tell(player, NamedTextColor.GREEN, "Warp '" + name + "' deleted.");
        } else {
            tell(player, NamedTextColor.RED, "No warp named '" + name + "'.");
        }
        return true;
    }

    // ------------------------------------------------------------------ back

    private boolean back(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        LocationData back = module.backLocation(player.getUniqueId());
        if (back == null) {
            tell(player, NamedTextColor.RED, "Nowhere to go back to yet.");
            return true;
        }
        teleport(player, back, "your previous location");
        return true;
    }

    // ------------------------------------------------------------------- msg

    private boolean msg(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        if (args.length < 2) {
            tell(player, NamedTextColor.RED, "Usage: /msg <player> <message>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            tell(player, NamedTextColor.RED, "Player '" + args[0] + "' is not online.");
            return true;
        }
        String message = String.join(" ", List.of(args).subList(1, args.length));
        deliver(player, target, message);
        return true;
    }

    private boolean reply(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        if (args.length < 1) {
            tell(player, NamedTextColor.RED, "Usage: /r <message>");
            return true;
        }
        UUID partnerId = module.msgPartner(player.getUniqueId());
        Player target = partnerId != null ? Bukkit.getPlayer(partnerId) : null;
        if (target == null) {
            tell(player, NamedTextColor.RED, "Nobody to reply to (or they went offline).");
            return true;
        }
        deliver(player, target, String.join(" ", args));
        return true;
    }

    private void deliver(Player from, Player to, String message) {
        module.setMsgPartners(from.getUniqueId(), to.getUniqueId());
        from.sendMessage(Component.text("[You -> " + to.getName() + "] ", NamedTextColor.LIGHT_PURPLE)
                .append(Component.text(message, NamedTextColor.GRAY)));
        to.sendMessage(Component.text("[" + from.getName() + " -> you] ", NamedTextColor.LIGHT_PURPLE)
                .append(Component.text(message, NamedTextColor.GRAY)));
    }

    // ------------------------------------------------------------------- afk

    private boolean afk(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        boolean nowAfk = module.toggleAfk(player.getUniqueId());
        boolean broadcast = plugin.getConfig().getBoolean("essentials.afk.broadcast", true);
        if (broadcast) {
            Bukkit.broadcast(Component.text(player.getName()
                    + (nowAfk ? " is now AFK." : " is no longer AFK."), NamedTextColor.GRAY));
        } else {
            tell(player, NamedTextColor.GRAY, nowAfk ? "You are now AFK." : "You are no longer AFK.");
        }
        return true;
    }

    // --------------------------------------------------------------- helpers

    private void teleport(Player player, LocationData destination, String label) {
        Location location = Locations.toBukkit(destination);
        if (location == null) {
            tell(player, NamedTextColor.RED, "That location's world no longer exists.");
            return;
        }
        player.teleport(location);
        tell(player, NamedTextColor.GREEN, "Teleported to " + label + ".");
    }

    private Player asPlayer(CommandSender sender) {
        if (sender instanceof Player player) return player;
        sender.sendMessage(Component.text("That command is for players only. "
                + "Console can use /core help and /warps.", NamedTextColor.RED));
        return null;
    }

    private void tell(Player player, NamedTextColor color, String message) {
        player.sendMessage(Component.text(message, color));
    }

    // ---------------------------------------------------------- tab complete

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase();
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase();
        List<String> options = new ArrayList<>();
        switch (name) {
            case "sethome", "home", "delhome" -> {
                if (sender instanceof Player player) {
                    options.addAll(module.homes().homeNames(player.getUniqueId()));
                }
            }
            case "warp", "delwarp", "setwarp" -> options.addAll(module.warps().keySet());
            case "tpa", "msg" -> {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (!online.equals(sender)) options.add(online.getName());
                }
            }
            default -> {
                return List.of();
            }
        }
        options.removeIf(option -> !option.toLowerCase().startsWith(prefix));
        return options;
    }
}
