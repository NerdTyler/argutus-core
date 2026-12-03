package com.argutus.core.skills;

import com.argutus.core.ArgutusCore;
import com.argutus.core.jobs.Job;
import com.argutus.core.jobs.JobBook;
import com.argutus.core.jobs.JobsModule;
import com.argutus.core.module.CoreModule;
import com.argutus.core.module.Format;
import com.argutus.core.module.ModuleLookup;
import com.argutus.core.storage.PlayerFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Skills module (Phase 3): six passive skills, 1:1 with the Phase 2 jobs.
 * Base XP flows from the first swing (Decision 1 - the money cap is never a
 * gate on progress); past the jobs daily cap, overflow lands here at the
 * bonus rate instead of banking. Perks are passive only (Decision 2),
 * Combat power is mobs-only with a whisper of PvP knockback smoothing
 * (Decision 3), and perk power freezes at the level cap while levels keep
 * counting (Decision 4, Diablo-style).
 *
 * Coordination with the jobs module goes through the core plugin: this
 * module finds the live JobsModule, folds its banked overflow into skill
 * XP on first enable, registers as its overflow handler, and consults its
 * placed-block tracker + spawner PDC tag for the anti-farm guards - there
 * is deliberately no second tracker.
 *
 * Persistence: the shared per-player files (players/<uuid>.yml, "skills"
 * section - loaded on join, saved for online players only, so the
 * directory can be shared between servers). Lifetime XP totals per
 * player; levels are derived, never stored. A retired skills.yml
 * monolith, when present, is imported per-player on join.
 */
public class SkillsModule implements CoreModule {

    private final ArgutusCore plugin;
    private final SkillBook book = new SkillBook();

    private JobsModule jobsModule;
    private PlayerFiles playerFiles;
    /** Records parsed from the retired skills.yml, consumed on join-import. */
    private final Map<UUID, SkillBook.PlayerData> legacy = new HashMap<>();
    private boolean dirty;

    // Cached config values (refreshed by readConfig on enable/reload).
    private double curveBase = 100;
    private double curveGrowth = 5;
    private int perkCapLevel = 50;
    private double overflowBonusMultiplier = 3.0;
    private double overflowBankConversion = 1.0;
    private double overflowFallbackXp = 1.0;
    private boolean levelupMessage = true;
    private boolean levelupSound = true;
    private double spawnerXpFraction = 0.10;
    private double combatDamagePerLevel = 0.004;
    private double combatKnockbackPerLevel = 0.002;
    private double combatKnockbackMax = 0.10;
    private final Map<Skill, Double> perkPerLevel = new EnumMap<>(Skill.class);
    private SkillRates rates = new SkillRates();
    // Hybrid modpack support: same modded-crop set the jobs module reads
    // (jobs.modded-crops / jobs.modded-crop-max-age in the shared config) -
    // the Farming XP maturity gate mirrors the Farmer pay gate.
    private java.util.Set<String> moddedCrops = java.util.Set.of();
    private int moddedCropMaxAge = 7;

    public SkillsModule(ArgutusCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "skills";
    }

    @Override
    public boolean enable() {
        readConfig();
        playerFiles = plugin.players();
        loadLegacy();

        if (jobs() == null) {
            plugin.getLogger().info("Skills module: jobs module not active - base XP only "
                    + "(no overflow routing, no placed-block guard). The seam stays "
                    + "live: if the jobs module enables later it is picked up on "
                    + "first use (audit MED-12).");
        }

        SkillsMenus menus = new SkillsMenus(this);
        SkillsCommands commands = new SkillsCommands(this, menus);
        if (plugin.getCommand("skills") != null) {
            plugin.getCommand("skills").setExecutor(commands);
            plugin.getCommand("skills").setTabCompleter(commands);
        }
        if (plugin.getCommand("skill") != null) {
            plugin.getCommand("skill").setExecutor(commands);
            plugin.getCommand("skill").setTabCompleter(commands);
        }
        plugin.getServer().getPluginManager().registerEvents(menus, plugin);
        plugin.getServer().getPluginManager().registerEvents(new SkillsListener(this), plugin);

        long saveTicks = Math.max(10, plugin.getConfig().getInt("skills.save-seconds", 120)) * 20L;
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (dirty) saveAll();
        }, saveTicks, saveTicks);

        plugin.getLogger().info("Skills module enabled: " + Skill.values().length
                + " skills, curve base " + Format.trimNumber(curveBase) + " / growth " + Format.trimNumber(curveGrowth)
                + ", perk power cap level " + perkCapLevel + ".");
        return true;
    }

    @Override
    public void disable() {
        if (jobsModule != null) {
            jobsModule.setOverflowHandler(null);
        }
        saveAll();
    }

    @Override
    public void reload() {
        readConfig();
    }

    @Override
    public String menuCommand() {
        return "skills menu";
    }

    @Override
    public List<String> helpLines() {
        return List.of(
                "/skills - your six skill levels and progress",
                "/skills menu - the skills GUI (overview + per-skill detail)",
                "/skill <name> - one skill in detail (level, XP, current perks)",
                "Skills: mining, woodcutting, excavation, farming, fishing, combat");
    }

    // ------------------------------------------------------------ config

    private void readConfig() {
        curveBase = plugin.getConfig().getDouble("skills.curve-base", 100);
        curveGrowth = plugin.getConfig().getDouble("skills.curve-growth", 5);
        perkCapLevel = plugin.getConfig().getInt("skills.perk-cap-level", 50);
        overflowBonusMultiplier = plugin.getConfig().getDouble("skills.overflow-bonus-multiplier", 3.0);
        overflowBankConversion = plugin.getConfig().getDouble("skills.overflow-bank-conversion", 1.0);
        overflowFallbackXp = plugin.getConfig().getDouble("skills.overflow-fallback-xp", 1.0);
        levelupMessage = plugin.getConfig().getBoolean("skills.levelup-message", true);
        levelupSound = plugin.getConfig().getBoolean("skills.levelup-sound", true);
        spawnerXpFraction = plugin.getConfig().getDouble("skills.combat-spawner-xp-fraction", 0.10);
        combatDamagePerLevel = plugin.getConfig().getDouble("skills.combat-damage-per-level", 0.004);
        combatKnockbackPerLevel = plugin.getConfig().getDouble("skills.combat-knockback-per-level", 0.002);
        combatKnockbackMax = plugin.getConfig().getDouble("skills.combat-knockback-max", 0.10);
        perkPerLevel.clear();
        perkPerLevel.put(Skill.MINING, plugin.getConfig().getDouble("skills.mining-double-drop-per-level", 0.005));
        perkPerLevel.put(Skill.WOODCUTTING, plugin.getConfig().getDouble("skills.woodcutting-double-log-per-level", 0.005));
        perkPerLevel.put(Skill.EXCAVATION, plugin.getConfig().getDouble("skills.excavation-treasure-per-level", 0.002));
        perkPerLevel.put(Skill.FARMING, plugin.getConfig().getDouble("skills.farming-double-yield-per-level", 0.005));
        perkPerLevel.put(Skill.FISHING, plugin.getConfig().getDouble("skills.fishing-double-catch-per-level", 0.005));

        SkillRates table = new SkillRates();
        ConfigurationSection xpSection = plugin.getConfig().getConfigurationSection("skills.xp");
        if (xpSection != null) {
            for (String skillKey : xpSection.getKeys(false)) {
                Skill skill = Skill.byId(skillKey).orElse(null);
                ConfigurationSection section = xpSection.getConfigurationSection(skillKey);
                if (skill == null || section == null) continue;
                for (String key : section.getKeys(false)) {
                    table.put(skill, key, section.getDouble(key));
                }
            }
        }
        ConfigurationSection treasureSection =
                plugin.getConfig().getConfigurationSection("skills.treasure.excavation");
        if (treasureSection != null) {
            for (String key : treasureSection.getKeys(false)) {
                table.putTreasure(key, treasureSection.getInt(key));
            }
        }
        rates = table;
        java.util.Set<String> crops = new java.util.HashSet<>();
        for (String name : plugin.getConfig().getStringList("jobs.modded-crops")) {
            crops.add(name.toUpperCase());
        }
        moddedCrops = java.util.Set.copyOf(crops);
        moddedCropMaxAge = plugin.getConfig().getInt("jobs.modded-crop-max-age", 7);
    }

    /** Hybrid modpack support: is this material a known modded crop whose
     *  maturity must be read from its block state string (see ModdedCrops)? */
    public boolean isModdedCrop(String materialName) {
        return materialName != null && moddedCrops.contains(materialName.toUpperCase());
    }

    /** The age at which a modded crop counts as mature (Pam's: 7, like wheat). */
    public int moddedCropMaxAge() {
        return moddedCropMaxAge;
    }

    // ------------------------------------------------- jobs module bridge

    /**
     * The live jobs module, resolved lazily (audit MED-12): the seam
     * is a per-call lookup until it succeeds, never a one-shot
     * enable-time scan. A jobs module that enables late is picked up
     * on the next call and wired as overflow handler at that moment;
     * once found it is cached (modules never unregister mid-session).
     */
    private JobsModule jobs() {
        if (jobsModule == null) {
            jobsModule = ModuleLookup.find(plugin.modules(), JobsModule.class);
            if (jobsModule != null) {
                jobsModule.setOverflowHandler(this::handleOverflow);
                plugin.getLogger().info("Skills module: jobs module picked up - overflow "
                        + "routing and the placed-block guard are live.");
            }
        }
        return jobsModule;
    }

    /**
     * Per-player conversion, run when a player's records load on join:
     * any Phase 2 banked overflow in their jobs record becomes skill XP
     * for the matching skill (banked XP was promised as XP, so it
     * converts 1:1 at the default rate), and the bank zeroes - from then
     * on overflow routes live through handleOverflow instead. In steady
     * state the bank is always empty and this is a no-op.
     */
    private void foldBankedOverflow(UUID id) {
        JobsModule jobs = jobs();
        if (jobs == null) return;
        if (!jobs.book().has(id)) jobs.loadPlayer(id);
        JobBook.PlayerData jobData = jobs.book().view().get(id);
        if (jobData == null || jobData.bankedXp().isEmpty()) return;
        Map<String, Double> bank = jobData.bankedXp();
        double converted = 0;
        for (Map.Entry<String, Double> bucketEntry : Map.copyOf(bank).entrySet()) {
            Skill skill = Skill.fromBucket(bucketEntry.getKey()).orElse(null);
            if (skill == null) continue;
            double xp = SkillMath.convertBank(bucketEntry.getValue(), overflowBankConversion);
            if (xp > 0) {
                book.grant(id, skill, xp);
                converted += xp;
            }
        }
        bank.clear();
        jobs.savePlayer(id);
        if (converted > 0) {
            dirty = true;
            savePlayer(id);
            plugin.getLogger().info("Skills module: converted " + Format.trimNumber(converted)
                    + " banked overflow XP into skill XP for " + id + ".");
        }
    }

    /**
     * Live overflow routing (called by the jobs module when a post-cap
     * action would have banked): the action's base skill XP at the bonus
     * multiplier. Returns the XP awarded, for the jobs action-bar note.
     */
    private double handleOverflow(Player player, Job job, String actionKey, double overflowAmount) {
        Skill skill = Skill.fromJob(job);
        double baseXp = rates.rate(skill, actionKey);
        if (baseXp <= 0) baseXp = overflowFallbackXp;
        double xp = SkillMath.bonusXp(baseXp, overflowBonusMultiplier);
        awardXp(player, skill, xp);
        return xp;
    }

    // ------------------------------------------------------------ awarding

    /** Awards XP and announces level-ups (message + optional sound). */
    public void awardXp(Player player, Skill skill, double amount) {
        if (amount <= 0) return;
        UUID id = player.getUniqueId();
        int before = levelOf(id, skill);
        book.grant(id, skill, amount);
        dirty = true;
        int after = levelOf(id, skill);
        if (after > before) {
            if (levelupMessage) {
                player.sendMessage(Component.text(skill.displayName() + " is now level " + after + "!",
                        NamedTextColor.AQUA));
            }
            if (levelupSound) {
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.2f);
            }
        }
    }

    // ------------------------------------------------------------ accessors

    public SkillBook book() {
        return book;
    }

    public SkillRates rates() {
        return rates;
    }

    public ArgutusCore plugin() {
        return plugin;
    }

    public int levelOf(UUID player, Skill skill) {
        return SkillMath.levelFor(book.xp(player, skill), curveBase, curveGrowth);
    }

    public SkillMath.Progress progressOf(UUID player, Skill skill) {
        return SkillMath.progress(book.xp(player, skill), curveBase, curveGrowth);
    }

    public int perkCapLevel() {
        return perkCapLevel;
    }

    public double spawnerXpFraction() {
        return spawnerXpFraction;
    }

    /** Double-drop / treasure / double-catch chance for a block-or-fish skill. */
    public double perkChance(UUID player, Skill skill) {
        Double perLevel = perkPerLevel.get(skill);
        if (perLevel == null) return 0;
        return SkillMath.perkChance(levelOf(player, skill), perLevel, perkCapLevel);
    }

    /** Combat damage bonus vs mobs, as a fraction (0.20 = +20%). */
    public double combatDamageBonus(UUID player) {
        return SkillMath.perkFraction(levelOf(player, Skill.COMBAT),
                combatDamagePerLevel, perkCapLevel, 1.0);
    }

    /** PvP knockback-resistance smoothing for the defending player (at most the config max). */
    public double combatKnockbackBonus(UUID player) {
        return SkillMath.perkFraction(levelOf(player, Skill.COMBAT),
                combatKnockbackPerLevel, perkCapLevel, combatKnockbackMax);
    }

    // ------------------------------------------- cross-plugin snapshot API

    /**
     * CROSS-PLUGIN API - the C-1 seam (v1.7.14, for ArgutusMmo Ch.1):
     * a read-only reflective snapshot of a player's six skill levels
     * plus their Combat perk values (the damage bonus vs mobs and the
     * PvP knockback-resistance smoothing, exactly as
     * {@link #combatDamageBonus(UUID)} and
     * {@link #combatKnockbackBonus(UUID)} compute them).
     *
     * <p>External plugins reach this reflectively, the house hook
     * pattern: {@code ArgutusCore#modules()} -> the module whose
     * {@code name()} is {@code "skills"} -> this method. The result
     * is a {@link SkillSnapshot}: an immutable record of primitives
     * copied at call time, so it carries no mutation path back into
     * Core state and later XP gains never move it.
     *
     * <p>Read-only and null-safe, in the BlueprintHook discipline: an
     * unknown or fresh player (or a null id) yields the default
     * snapshot - every skill at its starting level, Combat perks at
     * their starting-level values - never null, never an exception.
     * Settled skills law is untouched: passives only, perk power
     * still caps at the perk-cap level inside the values read here.
     */
    public SkillSnapshot skillSnapshot(UUID player) {
        if (player == null) {
            int base = SkillMath.levelFor(0, curveBase, curveGrowth);
            return new SkillSnapshot(base, base, base, base, base, base,
                    SkillMath.perkFraction(base, combatDamagePerLevel, perkCapLevel, 1.0),
                    SkillMath.perkFraction(base, combatKnockbackPerLevel, perkCapLevel, combatKnockbackMax));
        }
        return new SkillSnapshot(
                levelOf(player, Skill.MINING),
                levelOf(player, Skill.WOODCUTTING),
                levelOf(player, Skill.EXCAVATION),
                levelOf(player, Skill.FARMING),
                levelOf(player, Skill.FISHING),
                levelOf(player, Skill.COMBAT),
                combatDamageBonus(player),
                combatKnockbackBonus(player));
    }

    /** Runs a task on the next tick (used by the listener's attribute restore). */
    public void runNextTick(Runnable task) {
        plugin.getServer().getScheduler().runTask(plugin, task);
    }

    // ------------------------------------------------------- jobs guards

    /**
     * True when this block sits in the jobs module's placed-block tracker
     * (player-placed blocks grant no skill XP). Consults the ONE tracker
     * through the jobs module - skills never keeps its own.
     */
    public boolean isPlayerPlaced(Block block) {
        JobsModule jobs = jobs();
        if (jobs == null) return false;
        String key = com.argutus.core.jobs.PlacedTracker.key(block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ());
        return jobs.tracker().contains(key);
    }

    /** True when the entity carries the jobs module's spawner-born PDC tag. */
    public boolean isSpawnerBorn(Entity entity) {
        JobsModule jobs = jobs();
        if (jobs == null || jobs.spawnerKey() == null) return false;
        return entity.getPersistentDataContainer().has(jobs.spawnerKey(), PersistentDataType.BYTE);
    }

    // ----------------------------------------------------------- persistence

    /**
     * Join-time load: reads the player's "skills" section fresh from
     * their per-player file (importing from the retired skills.yml when
     * the section is absent - the import is persisted immediately, so it
     * can never fire twice), then folds any banked jobs overflow.
     */
    public void loadPlayer(UUID id) {
        if (book.has(id)) return;
        playerFiles.load(id);
        ConfigurationSection section = playerFiles.data(id).getConfigurationSection("skills");
        SkillBook.PlayerData data = section != null ? parsePlayer(section) : legacy.remove(id);
        if (data == null) data = new SkillBook.PlayerData();
        book.loadPlayer(id, data);
        if (section == null) savePlayer(id);
        foldBankedOverflow(id);
    }

    /** Quit-time: persist the record, then drop it from memory. */
    public void onPlayerQuit(UUID id) {
        savePlayer(id);
        book.evict(id);
    }

    /** Writes one loaded player's record into their per-player file. */
    public void savePlayer(UUID id) {
        SkillBook.PlayerData data = book.view().get(id);
        if (data == null) return;
        YamlConfiguration yaml = playerFiles.data(id);
        yaml.set("skills", null);
        ConfigurationSection section = yaml.createSection("skills");
        for (Map.Entry<Skill, Double> xp : data.xp().entrySet()) {
            if (xp.getValue() > 0) {
                section.set(xp.getKey().id(), xp.getValue());
            }
        }
        playerFiles.save(id);
    }

    /**
     * Saves every currently loaded (online) player's record. Offline
     * players' files are never touched - that is what makes the shared
     * players/ directory safe.
     */
    public void saveAll() {
        for (UUID id : List.copyOf(book.view().keySet())) {
            savePlayer(id);
        }
        dirty = false;
    }

    private static SkillBook.PlayerData parsePlayer(ConfigurationSection section) {
        Map<Skill, Double> xp = new EnumMap<>(Skill.class);
        for (String skillKey : section.getKeys(false)) {
            Skill.byId(skillKey).ifPresent(skill -> xp.put(skill, section.getDouble(skillKey)));
        }
        SkillBook.PlayerData data = new SkillBook.PlayerData();
        data.restore(xp);
        return data;
    }

    /** Parses the retired skills.yml monolith once, for join-time import. */
    private void loadLegacy() {
        File legacyFile = new File(plugin.getDataFolder(), "skills.yml");
        if (!legacyFile.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(legacyFile);
        ConfigurationSection players = yaml.getConfigurationSection("players");
        if (players == null) return;
        for (String uuidKey : players.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(uuidKey);
            } catch (IllegalArgumentException e) {
                continue;
            }
            ConfigurationSection section = players.getConfigurationSection(uuidKey);
            if (section == null) continue;
            legacy.put(uuid, parsePlayer(section));
        }
        if (!legacy.isEmpty()) {
            plugin.getLogger().info("Skills module: " + legacy.size()
                    + " legacy record(s) in skills.yml will import per-player on join.");
        }
    }
}
