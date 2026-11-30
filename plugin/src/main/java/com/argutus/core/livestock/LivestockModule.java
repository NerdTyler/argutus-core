package com.argutus.core.livestock;

import com.argutus.core.ArgutusCore;
import com.argutus.core.jobs.Job;
import com.argutus.core.jobs.JobsModule;
import com.argutus.core.module.CoreModule;
import com.argutus.core.module.ModuleLookup;
import com.argutus.core.skills.Skill;
import com.argutus.core.skills.SkillsModule;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Livestock module (Phase 5, Tyler's order 2026-11-27 22:02 - "add
 * livestock to farming"): animal husbandry for the Farmer job and the
 * Farming skill, mirroring the crop side's discipline exactly. Money
 * flows through JobsModule.earn under Job.FARMER (multiclass
 * multiplier, daily cap, overflow to Farming XP - the locked numbers
 * are the jobs module's, untouched); base Farming XP flows through
 * SkillsModule.awardXp. The module keeps NO economy state of its own:
 * provenance lives in the animals' persistent data, and the only
 * in-memory state is the per-animal milk/shear cooldowns (anti-spam
 * gates, not economy state).
 *
 * Coordination mirrors the feller module: this module finds the live
 * JobsModule/SkillsModule through the core plugin and credits through
 * them. Without the jobs module there is no Farmer job to pay into,
 * so the module disables itself; without skills, money still pays and
 * overflow banks in the jobs book exactly as in Phase 2.
 */
public class LivestockModule implements CoreModule {

    private final ArgutusCore plugin;

    private JobsModule jobsModule;
    private SkillsModule skillsModule;
    private NamespacedKey farmerKey;
    private NamespacedKey breederKey;
    private NamespacedKey raisedUnpaidKey;
    private NamespacedKey eggKey;
    private LivestockMenus menus;

    // Cached config values (refreshed by readConfig on enable/reload).
    private LivestockRates moneyRates = new LivestockRates();
    private LivestockRates xpRates = new LivestockRates();
    private long milkCooldownMillis = 300_000;
    private long shearCooldownMillis = 120_000;
    private int matureCheckSeconds = 30;

    /** Per-animal (entity UUID) last-paid timestamps for the cooldown gates. */
    private final Map<UUID, Long> milkUses = new ConcurrentHashMap<>();
    private final Map<UUID, Long> shearUses = new ConcurrentHashMap<>();

    public LivestockModule(ArgutusCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "livestock";
    }

    @Override
    public boolean enable() {
        if (jobsModule() == null) {
            plugin.getLogger().warning("Livestock module: jobs module is not active - "
                    + "there is no Farmer job to pay into, so livestock is disabled. "
                    + "The rest of ArgutusCore is unaffected.");
            return false;
        }
        farmerKey = new NamespacedKey(plugin, Provenance.KEY_FARMER);
        breederKey = new NamespacedKey(plugin, Provenance.KEY_BREEDER);
        raisedUnpaidKey = new NamespacedKey(plugin, Provenance.KEY_RAISED_UNPAID);
        eggKey = new NamespacedKey(plugin, Provenance.KEY_EGG);
        readConfig();

        menus = new LivestockMenus(this);
        LivestockCommands commands = new LivestockCommands(this, menus);
        if (plugin.getCommand("livestock") != null) {
            plugin.getCommand("livestock").setExecutor(commands);
            plugin.getCommand("livestock").setTabCompleter(commands);
        }
        plugin.getServer().getPluginManager().registerEvents(new LivestockListener(this), plugin);
        plugin.getServer().getPluginManager().registerEvents(menus, plugin);

        long checkTicks = Math.max(5, matureCheckSeconds) * 20L;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::scanForMatured, checkTicks, checkTicks);

        plugin.getLogger().info("Livestock module enabled: husbandry pays through the Farmer job "
                + "(daily cap " + jobsModule().dailyCap() + "), provenance tracked on the animals; "
                + (skillsModule() != null ? "Farming XP live." : "skills module off - money only."));
        return true;
    }

    @Override
    public void disable() {
        milkUses.clear();
        shearUses.clear();
    }

    @Override
    public void reload() {
        readConfig();
    }

    @Override
    public String menuCommand() {
        return "livestock";
    }

    @Override
    public List<String> helpLines() {
        return List.of(
                "/livestock - your herd panel (GUI)",
                "/livestock status - your provenance herd, in text",
                "/livestock rates - what each husbandry activity pays",
                "/livestock rules - the provenance law, in short",
                "Only animals you breed pay - wild, spawner, egg and shop animals earn nothing");
    }

    // ------------------------------------------------------------ config

    private void readConfig() {
        milkCooldownMillis = Math.round(plugin.getConfig().getDouble("livestock.milk-cooldown-seconds", 300) * 1000L);
        shearCooldownMillis = Math.round(plugin.getConfig().getDouble("livestock.shear-cooldown-seconds", 120) * 1000L);
        matureCheckSeconds = plugin.getConfig().getInt("livestock.mature-check-seconds", 30);
        moneyRates = readRates("livestock.rates");
        xpRates = readRates("livestock.xp");
    }

    private LivestockRates readRates(String sectionPath) {
        LivestockRates table = new LivestockRates();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection(sectionPath);
        if (section == null) return table;
        for (String activityKey : section.getKeys(false)) {
            LivestockRates.Activity activity = LivestockRates.Activity.byId(activityKey).orElse(null);
            ConfigurationSection activitySection = section.getConfigurationSection(activityKey);
            if (activity == null || activitySection == null) continue;
            for (String entityKey : activitySection.getKeys(false)) {
                table.put(activity, entityKey, activitySection.getDouble(entityKey));
            }
        }
        return table;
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
    public JobsModule jobsModule() {
        if (jobsModule == null) {
            jobsModule = ModuleLookup.find(plugin.modules(), JobsModule.class);
        }
        return jobsModule;
    }

    /** The live skills module, resolved lazily like {@link #jobsModule()}. */
    public SkillsModule skillsModule() {
        if (skillsModule == null) {
            skillsModule = ModuleLookup.find(plugin.modules(), SkillsModule.class);
        }
        return skillsModule;
    }

    public LivestockRates moneyRates() {
        return moneyRates;
    }

    public LivestockRates xpRates() {
        return xpRates;
    }

    public NamespacedKey farmerKey() {
        return farmerKey;
    }

    public NamespacedKey breederKey() {
        return breederKey;
    }

    public NamespacedKey raisedUnpaidKey() {
        return raisedUnpaidKey;
    }

    public NamespacedKey eggKey() {
        return eggKey;
    }

    /** Money formatting through the jobs module's economy handle (falls back to $). */
    public String formatMoney(double amount) {
        JobsModule jobs = jobsModule();
        return jobs != null ? jobs.formatMoney(amount) : String.format("$%.2f", amount);
    }

    // ---------------------------------------------------------- provenance

    /** True when the entity carries farmer provenance (see Provenance). */
    public boolean isProvenance(Entity entity) {
        return entity.getPersistentDataContainer().has(farmerKey, PersistentDataType.BYTE);
    }

    /** The UUID of the player whose breeding created this animal's provenance, if recorded. */
    public UUID breederOf(Entity entity) {
        String raw = entity.getPersistentDataContainer().get(breederKey, PersistentDataType.STRING);
        if (raw == null) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Tags a newborn with provenance, its breeder of record, and an unpaid raising credit. */
    public void tagNewborn(LivingEntity baby, UUID breeder) {
        PersistentDataContainer pdc = baby.getPersistentDataContainer();
        pdc.set(farmerKey, PersistentDataType.BYTE, (byte) 1);
        pdc.set(breederKey, PersistentDataType.STRING, breeder.toString());
        if (baby instanceof Ageable ageable && !ageable.isAdult()) {
            pdc.set(raisedUnpaidKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    /**
     * Whether the player currently holds the Farmer job - the one
     * computation behind the herd/status pair's not-a-Farmer notice
     * (FA-CORE-1, 1.7.8): the text status and the GUI Herd view both
     * read it here, so the two legs judge the viewer identically.
     * False when the jobs module is absent (there is no Farmer job
     * to hold).
     */
    public boolean isFarmer(UUID playerId) {
        JobsModule jobs = jobsModule();
        return jobs != null && jobs.book().data(playerId).jobs().contains(Job.FARMER);
    }

    // -------------------------------------------------------------- credit

    /**
     * Credits one husbandry activity: money through the Farmer job
     * (multiplier, cap and overflow are the jobs module's business) and
     * base Farming XP through the skills module, exactly as a mature
     * crop harvest credits both. The entity type name doubles as the
     * overflow action key, priced by the skills.xp.farming entity rows.
     */
    public void credit(Player player, LivestockRates.Activity activity, String entityType) {
        credit(player, activity, entityType, 1);
    }

    /**
     * Credits one husbandry activity {@code times} times over - the
     * per-unit money and XP rates scaled by the count (egg pickups pay
     * per egg actually taken, audit B-2.1). A non-positive count
     * credits nothing.
     */
    public void credit(Player player, LivestockRates.Activity activity, String entityType, int times) {
        if (times <= 0) return;
        JobsModule jobs = jobsModule();
        if (jobs != null) {
            double money = moneyRates.payout(activity, entityType, times);
            if (money > 0) {
                jobs.earn(player, Job.FARMER, money, entityType);
            }
        }
        SkillsModule skills = skillsModule();
        if (skills != null) {
            double xp = xpRates.payout(activity, entityType, times);
            if (xp > 0) {
                skills.awardXp(player, Skill.FARMING, xp);
            }
        }
    }

    /**
     * Settles the raising credit for one animal when it is due
     * (provenance baby now adult, credit unpaid): pays the breeder of
     * record when they are online, and clears the tag either way once
     * paid. Called by the periodic scan and piggybacked on the paying
     * interactions (bred as a parent, shorn, milked, slaughtered), so
     * an animal that matured unobserved still settles. When the
     * breeder is offline the tag stays - the credit can still land at
     * a later scan or handling; it lapses only when the animal dies
     * unobserved with the breeder away.
     */
    public void settleRaising(LivingEntity animal) {
        PersistentDataContainer pdc = animal.getPersistentDataContainer();
        boolean unpaid = pdc.has(raisedUnpaidKey, PersistentDataType.BYTE);
        boolean adult = animal instanceof Ageable ageable && ageable.isAdult();
        if (!Provenance.raisingDue(isProvenance(animal), unpaid, adult)) return;
        UUID breeder = breederOf(animal);
        if (breeder == null) {
            pdc.remove(raisedUnpaidKey);
            return;
        }
        Player player = Bukkit.getPlayer(breeder);
        if (player == null) return; // breeder offline: leave the tag for a later settle
        credit(player, LivestockRates.Activity.RAISE, animal.getType().name());
        pdc.remove(raisedUnpaidKey);
    }

    /** Periodic scan: settle raising credits on loaded animals that have grown up. */
    private void scanForMatured() {
        for (World world : Bukkit.getWorlds()) {
            for (LivingEntity entity : world.getLivingEntities()) {
                if (entity instanceof Ageable
                        && entity.getPersistentDataContainer().has(raisedUnpaidKey, PersistentDataType.BYTE)) {
                    settleRaising(entity);
                }
            }
        }
    }

    // ------------------------------------------------------------ cooldowns

    /** Milk gate: true (and records the use) when this animal may pay for milking now. */
    public boolean tryMilkCooldown(UUID animalId) {
        return tryCooldown(milkUses, animalId, milkCooldownMillis);
    }

    /** Shear gate: true (and records the use) when this animal may pay for shearing now. */
    public boolean tryShearCooldown(UUID animalId) {
        return tryCooldown(shearUses, animalId, shearCooldownMillis);
    }

    private boolean tryCooldown(Map<UUID, Long> uses, UUID animalId, long cooldownMillis) {
        long now = System.currentTimeMillis();
        Long last = uses.get(animalId);
        if (!Provenance.cooldownReady(last != null ? last : 0L, now, cooldownMillis)) return false;
        uses.put(animalId, now);
        return true;
    }

    // ---------------------------------------------------------------- herd

    /**
     * Tallies one player's provenance animals among LOADED entities
     * (the panel and the text status both render this). Unloaded
     * animals are not lost - their tags ride with them - they are
     * simply not counted until their chunk loads.
     */
    public HerdBook herdOf(UUID breeder) {
        HerdBook book = new HerdBook();
        for (World world : Bukkit.getWorlds()) {
            for (LivingEntity entity : world.getLivingEntities()) {
                if (!isProvenance(entity)) continue;
                if (!breeder.equals(breederOf(entity))) continue;
                boolean adult = !(entity instanceof Ageable ageable) || ageable.isAdult();
                book.add(entity.getType().name(), adult);
            }
        }
        return book;
    }
}
