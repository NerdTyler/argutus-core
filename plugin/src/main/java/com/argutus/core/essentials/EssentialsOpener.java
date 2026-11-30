package com.argutus.core.essentials;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * /essentials - opens the essentials GUI. The command takes no
 * arguments; it still registers a tab completer (returning nothing)
 * so every command in the plugin has one, per the interface law
 * (the /guide pattern, GuideCommands).
 */
public final class EssentialsOpener implements CommandExecutor, TabCompleter {

    private final EssentialsMenus menus;

    public EssentialsOpener(EssentialsMenus menus) {
        this.menus = menus;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player player) {
            menus.open(player);
        } else {
            sender.sendMessage("That command is for players only. "
                    + "Console can use /core help and /warps.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias,
                                      String[] args) {
        return List.of();
    }
}
