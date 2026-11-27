package com.argutus.core.market;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /market - opens the market GUI. No permission: every player. */
public class MarketCommands implements CommandExecutor {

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
}
