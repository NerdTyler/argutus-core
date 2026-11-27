package com.argutus.core;

import com.argutus.core.blueprint.BlueprintModule;
import com.argutus.core.module.CoreModule;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.List;

/**
 * Root /core command. Help aggregates each live module's help lines;
 * /core reload (admin) reloads the config and every module's cached values.
 */
public class CoreCommands implements CommandExecutor, TabCompleter {

    private final ArgutusCore plugin;

    public CoreCommands(ArgutusCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            return reload(sender);
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("blueprint")) {
            return blueprint(sender, args);
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            return help(sender);
        }
        sender.sendMessage(Component.text("Usage: /core help | /core reload | /core blueprint ...",
                NamedTextColor.RED));
        return true;
    }

    private boolean blueprint(CommandSender sender, String[] args) {
        BlueprintModule module = plugin.blueprintModule();
        if (module == null || !module.active()) {
            sender.sendMessage(Component.text("The blueprint service is not enabled.",
                    NamedTextColor.RED));
            return true;
        }
        String[] subArgs = java.util.Arrays.copyOfRange(args, 1, args.length);
        return module.commands().onCommand(sender, subArgs);
    }

    private boolean help(CommandSender sender) {
        sender.sendMessage(Component.text("ArgutusCore " + plugin.getDescription().getVersion(),
                NamedTextColor.GOLD));
        for (CoreModule module : plugin.modules()) {
            List<String> lines = module.helpLines();
            if (lines.isEmpty()) continue;
            sender.sendMessage(Component.text("[" + capitalize(module.name()) + "]", NamedTextColor.YELLOW));
            for (String line : lines) {
                sender.sendMessage(Component.text("  " + line, NamedTextColor.GRAY));
            }
        }
        if (sender.hasPermission("argutuscore.admin")) {
            sender.sendMessage(Component.text("Admin: /core reload - reload config",
                    NamedTextColor.GRAY));
        }
        return true;
    }

    private boolean reload(CommandSender sender) {
        if (!sender.hasPermission("argutuscore.admin")) {
            sender.sendMessage(Component.text("You do not have permission to reload ArgutusCore.",
                    NamedTextColor.RED));
            return true;
        }
        plugin.reloadModules();
        sender.sendMessage(Component.text("ArgutusCore config reloaded.", NamedTextColor.GREEN));
        plugin.getLogger().info("Config reloaded by " + sender.getName() + ".");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length >= 2 && args[0].equalsIgnoreCase("blueprint")) {
            BlueprintModule module = plugin.blueprintModule();
            if (module == null || !module.active()) return List.of();
            return module.commands().tabComplete(
                    java.util.Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase();
        List<String> options = new java.util.ArrayList<>(List.of("help", "blueprint"));
        if (sender.hasPermission("argutuscore.admin")) options.add("reload");
        options.removeIf(option -> !option.startsWith(prefix));
        return options;
    }

    private String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
