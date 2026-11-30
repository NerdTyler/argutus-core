package com.argutus.core;

import com.argutus.core.blueprint.BlueprintModule;
import com.argutus.core.module.CoreModule;
import com.argutus.core.module.Format;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.List;

/**
 * Root /core command. Help aggregates each live module's help lines;
 * /core menu is its GUI leg (the hub renders the same module list);
 * /core reload (admin) reloads the config and every module's cached values.
 */
public class CoreCommands implements CommandExecutor, TabCompleter {

    private final ArgutusCore plugin;
    private final CoreMenus menus;

    public CoreCommands(ArgutusCore plugin) {
        this.plugin = plugin;
        this.menus = new CoreMenus(plugin);
    }

    /** The hub menu listener; registered by the plugin on enable. */
    public CoreMenus menus() {
        return menus;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            return reload(sender);
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("blueprint")) {
            return blueprint(sender, args);
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("menu")) {
            return menu(sender);
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            return help(sender);
        }
        sender.sendMessage(Component.text(
                "Usage: /core help | /core menu | /core reload | /core blueprint ...",
                NamedTextColor.RED));
        return true;
    }

    private boolean menu(CommandSender sender) {
        if (!(sender instanceof org.bukkit.entity.Player player)) {
            sender.sendMessage(Component.text("The module hub is for players. "
                    + "Console can read the same list with /core help.",
                    NamedTextColor.RED));
            return true;
        }
        menus.open(player);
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
            sender.sendMessage(Component.text("[" + Format.capitalize(module.name()) + "]", NamedTextColor.YELLOW));
            for (String line : lines) {
                sender.sendMessage(Component.text("  " + line, NamedTextColor.GRAY));
            }
        }
        if (sender.hasPermission("argutuscore.admin")) {
            sender.sendMessage(Component.text("Admin: /core reload - reload config",
                    NamedTextColor.GRAY));
        }
        if (sender instanceof org.bukkit.entity.Player) {
            sender.sendMessage(Component.text("GUI: /core menu - this list as a menu, "
                    + "one button per module", NamedTextColor.GRAY));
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
            return module.commands().tabComplete(sender,
                    java.util.Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase();
        List<String> options = new java.util.ArrayList<>(List.of("help", "menu", "blueprint"));
        if (sender.hasPermission("argutuscore.admin")) options.add("reload");
        options.removeIf(option -> !option.startsWith(prefix));
        return options;
    }
}
