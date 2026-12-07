package com.argutus.core.market;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;

import java.util.List;

/**
 * Core's /market command, registered dynamically with the server's
 * command map - and only when ArgutusMarket is absent.
 *
 * The command used to be declared in plugin.yml, but plugin.yml
 * commands cannot be conditionally unregistered: the declaration
 * itself claims the bare /market name at load time, before any
 * enable-path check can run. ArgutusMarket declares /market in its
 * own plugin.yml, so Core had to give up the static declaration
 * entirely. Registering dynamically from MarketModule.enable() -
 * after the ArgutusMarket presence check - keeps the absent-case
 * behaviour identical (same name, description, usage, executor and
 * tab completer) while leaving the bare name wholly to
 * ArgutusMarket when it is installed.
 *
 * Execution delegates to {@link MarketCommands}; that executor
 * ignores its Command argument (it only needs the sender), so the
 * null passed here is safe.
 */
public final class MarketDynamicCommand extends Command {

    private final MarketCommands commands;

    public MarketDynamicCommand(MarketCommands commands) {
        super("market", "Open the market GUI (DivinityEconomy)", "/market", List.of());
        this.commands = commands;
    }

    @Override
    public boolean execute(CommandSender sender, String label, String[] args) {
        return commands.onCommand(sender, null, label, args);
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        return commands.onTabComplete(sender, null, alias, args);
    }
}
