package com.argutus.core.market;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * /market - opens the market GUI. No permission: every player. The
 * command takes no arguments; it still registers a tab completer
 * (returning nothing) so every command in the plugin has one, per
 * the interface law (the /guide and /essentials pattern).
 */
public class MarketCommands implements CommandExecutor, TabCompleter {

    private final MarketMenus menus;

    public MarketCommands(MarketMenus menus) {
        this.menus = menus;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("That command is for players only.",
                    NamedTextColor.RED));
            return true;
        }
        menus.open(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias,
                                      String[] args) {
        return List.of();
    }
}
