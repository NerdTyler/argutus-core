package com.argutus.core.guide;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * /guide - hands the sender a fresh copy of the new-player guide book.
 * No permission: every player may use it. The command takes no
 * arguments; it still registers a tab completer (returning nothing)
 * so every command in the plugin has one, per the interface law.
 */
public class GuideCommands implements CommandExecutor, TabCompleter {

    private final GuideModule module;

    public GuideCommands(GuideModule module) {
        this.module = module;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("That command is for players only. "
                    + "The guide text lives in guide-pages.txt in the plugin data folder.",
                    NamedTextColor.RED));
            return true;
        }
        module.giveBook(player);
        player.sendMessage(Component.text("Here is your copy of the " + GuideBook.TITLE + ".",
                NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias,
                                      String[] args) {
        return List.of();
    }
}
