package com.argutus.core.feller;

import com.argutus.core.ArgutusCore;
import com.argutus.core.jobs.JobsModule;
import com.argutus.core.jobs.PlacedTracker;
import com.argutus.core.module.CoreModule;
import com.argutus.core.module.ModuleLookup;
import com.argutus.core.skills.Skill;
import com.argutus.core.skills.SkillsModule;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Feller module (Phase 4, Tyler's order 2026-11-25 21:03): house tree
 * felling inside ArgutusCore, replacing the third-party TreeFeller plugin.
 * Break one log of a real tree with an axe and the rest of the tree comes
 * down as a deliberate cascade (Tyler's amendment, 21:05) - one log per
 * fell-delay-ticks, never an instant pop.
 *
 * Credit is the whole point of doing this in-house (Tyler's second 21:05
 * amendment): the hand-broken log flows through the normal BlockBreakEvent
 * handlers, and EVERY cascade log is credited individually through the same
 * public services those handlers call - JobsModule.earn for Woodcutting
 * pay and SkillsModule.awardXp for Woodcutting XP, plus the skills
 * double-log perk roll. No BlockBreakEvents are faked, and the cascade
 * carries no credit cap of its own: the only limits are the ones manual
 * chops already have (placed-block exclusion, daily money cap, overflow
 * routing, multiclass multiplier).
 *
 * Coordination mirrors the skills module: this module finds the live
 * JobsModule/SkillsModule through the core plugin and consults the jobs
 * placed-block tracker (the ONE tracker) for the placed-log guard.
 */
public class FellerModule implements CoreModule {

    private static final List<String> DEFAULT_AXES = List.of(
            "WOODEN_AXE", "STONE_AXE", "IRON_AXE", "GOLDEN_AXE", "DIAMOND_AXE", "NETHERITE_AXE");

    private final ArgutusCore plugin;
    private final Random random = new Random();

    private JobsModule jobsModule;
    private SkillsModule skillsModule;

    // Cached config values (refreshed by readConfig on enable/reload).
    private int maxBlocks = 500;
    private int fellDelayTicks = 2;
    private int leafRadius = 2;
    private boolean requireAxe = true;
    private boolean sneakDisables = true;
    private double exhaustionPerLog = 0.01;
    private Set<String> axeMaterials = new HashSet<>(DEFAULT_AXES);
    private Set<String> logTypes = Set.of();
    private Set<String> leafTypes = Set.of();

    public FellerModule(ArgutusCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "feller";
    }

    @Override
    public boolean enable() {
        readConfig();
        logTypes = tagNames(Tag.LOGS);
        leafTypes = tagNames(Tag.LEAVES);

        if (jobs() == null) {
            plugin.getLogger().info("Feller module: jobs module not active - felling works "
                    + "but pays nothing and the placed-log guard is off. The seam stays "
                    + "live: a jobs module that enables later is picked up on first "
                    + "use (audit MED-12).");
        }
        if (skills() == null) {
            plugin.getLogger().info("Feller module: skills module not active - felled logs "
                    + "grant no XP. The seam stays live: a skills module that enables "
                    + "later is picked up on first use (audit MED-12).");
        }

        plugin.getServer().getPluginManager().registerEvents(new FellerListener(this), plugin);

        plugin.getLogger().info("Feller module enabled: max " + maxBlocks + " blocks per fell, "
                + "cascade delay " + fellDelayTicks + " ticks/log, leaf radius " + leafRadius
                + ", jobs credit " + (jobs() != null ? "on" : "off")
                + ", skills credit " + (skills() != null ? "on" : "off") + ".");
        return true;
    }

    @Override
    public void disable() {
    }

    @Override
    public void reload() {
        readConfig();
    }

    @Override
    public List<String> helpLines() {
        return List.of(
                "Tree felling - break a tree's log with an axe (standing, not sneaking) and the "
                        + "whole tree cascades down; every log pays Woodcutting and grants Woodcutting XP");
    }

    // ------------------------------------------------------------ config

    private void readConfig() {
        maxBlocks = Math.max(1, plugin.getConfig().getInt("feller.max-blocks", 500));
        fellDelayTicks = Math.max(1, plugin.getConfig().getInt("feller.fell-delay-ticks", 2));
        leafRadius = Math.max(0, plugin.getConfig().getInt("feller.leaf-radius", 2));
        requireAxe = plugin.getConfig().getBoolean("feller.require-axe", true);
        sneakDisables = plugin.getConfig().getBoolean("feller.sneak-disables", true);
        exhaustionPerLog = plugin.getConfig().getDouble("feller.exhaustion-per-log", 0.01);
        List<String> configuredAxes = plugin.getConfig().getStringList("feller.axe-materials");
        if (!configuredAxes.isEmpty()) {
            Set<String> axes = new HashSet<>();
            for (String name : configuredAxes) axes.add(name.toUpperCase());
            axeMaterials = axes;
        }
    }

    private static Set<String> tagNames(Tag<Material> tag) {
        Set<String> names = new HashSet<>();
        if (tag != null) {
            for (Material material : tag.getValues()) {
                names.add(material.name());
            }
        }
        return names;
    }

    // ------------------------------------------------------------ accessors

    public ArgutusCore plugin() {
        return plugin;
    }

    /**
     * The live jobs module, resolved lazily (audit MED-12): a per-call
     * lookup until it succeeds, never a one-shot enable-time scan, so
     * a module that enables late is picked up. Once found it is cached
     * (modules never unregister mid-session).
     */
    public JobsModule jobs() {
        if (jobsModule == null) {
            jobsModule = ModuleLookup.find(plugin.modules(), JobsModule.class);
        }
        return jobsModule;
    }

    /** The live skills module, resolved lazily like {@link #jobs()}. */
    public SkillsModule skills() {
        if (skillsModule == null) {
            skillsModule = ModuleLookup.find(plugin.modules(), SkillsModule.class);
        }
        return skillsModule;
    }

    public int maxBlocks() {
        return maxBlocks;
    }

    public int fellDelayTicks() {
        return fellDelayTicks;
    }

    public int leafRadius() {
        return leafRadius;
    }

    public boolean requireAxe() {
        return requireAxe;
    }

    public boolean sneakDisables() {
        return sneakDisables;
    }

    public double exhaustionPerLog() {
        return exhaustionPerLog;
    }

    public Set<String> logTypes() {
        return logTypes;
    }

    public Set<String> leafTypes() {
        return leafTypes;
    }

    public boolean isLog(Material material) {
        return material != null && logTypes.contains(material.name());
    }

    public boolean isAxe(Material material) {
        return material != null && axeMaterials.contains(material.name());
    }

    /**
     * True when this block sits in the jobs module's placed-block tracker
     * (player-placed logs never fell and never pay). Consults the ONE
     * tracker through the jobs module, like the skills module does.
     */
    public boolean isPlayerPlaced(Block block) {
        JobsModule jobs = jobs();
        if (jobs == null) return false;
        String key = PlacedTracker.key(block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ());
        return jobs.tracker().contains(key);
    }

    // ------------------------------------------------------------ credit

    /**
     * Credits ONE felled log to the player through the exact services the
     * jobs and skills block-break listeners call for a manual chop:
     * JobsModule.earn (Woodcutting pay - membership, multiclass multiplier,
     * daily cap and overflow routing all live inside earn) and
     * SkillsModule.awardXp (Woodcutting XP + level-up notices), plus the
     * skills Woodcutting double-log perk roll, whose bonus drops land at
     * the tree's base like the rest of the cascade's drops.
     *
     * Called once per cascade log - no batching, no per-fell credit cap.
     */
    public void creditLog(Player player, Material logType, List<ItemStack> naturalDrops,
                          org.bukkit.Location dropBase) {
        String key = logType.name();
        JobsModule jobs = jobs();
        if (jobs != null) {
            jobs.rates().jobFor(key).ifPresent(job ->
                    jobs.earn(player, job, jobs.rates().rate(job, key), key));
        }
        SkillsModule skills = skills();
        if (skills != null) {
            double xp = skills.rates().rate(Skill.WOODCUTTING, key);
            if (xp > 0) {
                skills.awardXp(player, Skill.WOODCUTTING, xp);
            }
            // Double-log perk, rolled per log exactly as the skills listener
            // rolls it per manual break. naturalDrops was computed from the
            // standing block (the cascade has already felled it by now).
            double chance = skills.perkChance(player.getUniqueId(), Skill.WOODCUTTING);
            if (chance > 0 && random.nextDouble() < chance) {
                for (ItemStack drop : naturalDrops) {
                    if (drop != null && drop.getType() != Material.AIR) {
                        player.getWorld().dropItemNaturally(dropBase, drop.clone());
                    }
                }
            }
        }
    }
}
