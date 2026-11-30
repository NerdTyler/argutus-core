package com.argutus.core.skills;
import com.argutus.core.module.Format;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SkillsCommands implements CommandExecutor, TabCompleter {

    private final SkillsModule module;
    private final SkillsMenus menus;

    public SkillsCommands(SkillsModule module, SkillsMenus menus) {
        this.module = module;
        this.menus = menus;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (label.equalsIgnoreCase("skill")) {
            return detail(sender, args);
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("menu")) {
            Player player = asPlayer(sender);
            if (player == null) return true;
            menus.open(player);
            return true;
        }
        return overview(sender);
    }

    // -------------------------------------------------------------- overview

    private boolean overview(CommandSender sender) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        UUID id = player.getUniqueId();
        tell(player, NamedTextColor.GOLD, "Your skills:");
        for (Skill skill : Skill.values()) {
            SkillMath.Progress progress = module.progressOf(id, skill);
            tell(player, NamedTextColor.GRAY, "  " + skill.displayName() + ": level " + progress.level()
                    + " (" + Format.trimNumber(progress.xpIntoLevel()) + "/"
                    + Format.trimNumber(progress.xpToNext()) + " XP)");
        }
        tell(player, NamedTextColor.GRAY, "Perk power stops growing at level "
                + module.perkCapLevel() + " - levels past that are standing. /skill <name> for detail.");
        return true;
    }

    // ---------------------------------------------------------------- detail

    private boolean detail(CommandSender sender, String[] args) {
        Player player = asPlayer(sender);
        if (player == null) return true;
        if (args.length < 1) {
            tell(player, NamedTextColor.RED, "Usage: /skill <name> - mining, woodcutting, "
                    + "excavation, farming, fishing, combat");
            return true;
        }
        Skill skill = Skill.byId(args[0]).orElse(null);
        if (skill == null) {
            tell(player, NamedTextColor.RED, "No skill named '" + args[0]
                    + "'. Skills: mining, woodcutting, excavation, farming, fishing, combat.");
            return true;
        }
        UUID id = player.getUniqueId();
        SkillMath.Progress progress = module.progressOf(id, skill);
        double totalXp = module.book().xp(id, skill);
        tell(player, NamedTextColor.GOLD, skill.displayName() + ": level " + progress.level());
        tell(player, NamedTextColor.GRAY, "  XP: " + Format.trimNumber(totalXp) + " total - "
                + Format.trimNumber(progress.xpIntoLevel()) + "/"
                + Format.trimNumber(progress.xpToNext()) + " to level " + (progress.level() + 1));
        switch (skill) {
            case MINING -> tellPerk(player, "Double-drop chance on ores", module.perkChance(id, skill));
            case WOODCUTTING -> tellPerk(player, "Double-log chance", module.perkChance(id, skill));
            case EXCAVATION -> tellPerk(player, "Bonus treasure chance", module.perkChance(id, skill));
            case FARMING -> tellPerk(player, "Double-yield chance on mature crops", module.perkChance(id, skill));
            case FISHING -> tellPerk(player, "Double-catch chance", module.perkChance(id, skill));
            case COMBAT -> {
                tellPerk(player, "Damage bonus vs mobs", module.combatDamageBonus(id));
                tellPerk(player, "Knockback resistance when hit by a player", module.combatKnockbackBonus(id));
            }
        }
        if (progress.level() > module.perkCapLevel()) {
            tell(player, NamedTextColor.GRAY, "  Past the level " + module.perkCapLevel()
                    + " power cap - this level is standing only.");
        }
        return true;
    }

    private void tellPerk(Player player, String label, double fraction) {
        tell(player, NamedTextColor.GRAY, "  " + label + ": "
                + String.format("%.1f%%", fraction * 100));
    }

    // --------------------------------------------------------------- helpers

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
        if (command.getName().equalsIgnoreCase("skill") && args.length == 1) {
            for (Skill skill : Skill.values()) options.add(skill.id());
        }
        if (command.getName().equalsIgnoreCase("skills") && args.length == 1) {
            options.add("menu");
        }
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase();
        options.removeIf(option -> !option.toLowerCase().startsWith(prefix));
        return options;
    }
}
