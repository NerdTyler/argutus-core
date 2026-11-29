package com.argutus.core.jobs;

import com.argutus.core.ArgutusCore;
import com.argutus.core.module.CoreModule;
import com.argutus.core.storage.PlayerFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Jobs module (Phase 2): six jobs paying flat rates through Vault into the
 * server economy, with Tyler's locked design - anti-multiclass payout
 * penalty, daily money cap with overflow-XP banking, placed-block
 * anti-farm tracker, spawner fraction + bounty. Membership changes use
 * the 2026-11-28 model (initial selection all at once, then one swap
 * per Detroit day), which superseded the original 24h change cooldown.
 *
 * Payouts accumulate silently in the JobBook and settle into Vault on an
 * interval (and on quit/disable). No per-action chat spam, ever.
 * Persistence: player job data lives in the shared per-player files
 * (players/<uuid>.yml, "jobs" section - loaded on join, saved for online
 * players only, so the directory can be shared between servers); the
 * placed-block tracker is per-world and keeps its own placed-blocks.yml.
 * A retired jobs.yml monolith, when present, is imported per-player on
 * join (and its tracker list carried over) so nothing is lost.
 */
public class JobsModule implements CoreModule {

    /**
     * Live overflow routing, registered by the skills module (Phase 3) when
     * it is active. When a handler is set, post-cap overflow is converted
     * to skill XP immediately instead of accumulating in the bank; the
     * handler returns the XP it awarded (for the optional action-bar note).
     * With no handler (skills disabled), Phase 2 banking applies unchanged.
     */
    public interface OverflowHandler {
        double onOverflow(Player player, Job job, String actionKey, double overflowAmount);
    }

    private final ArgutusCore plugin;
    private OverflowHandler overflowHandler;
    private final JobBook book = new JobBook();
    private final PlacedTracker tracker = new PlacedTracker();
    private NamespacedKey spawnerKey;

    private Economy economy;
    private PlayerFiles playerFiles;
    private File trackerFile;
    private File legacyFile;
    /** Records parsed from the retired jobs.yml, consumed on join-import. */
    private final Map<UUID, JobBook.PlayerData> legacy = new HashMap<>();

    // Cached config values (refreshed by readConfig on enable/reload).
    private int maxJobs = 3;
    private List<Double> multipliers = List.of(1.0, 0.7, 0.45);
    private double dailyCap = 1000;
    private double spawnerFraction = 0.10;
    private double spawnerBounty = 500;
    private boolean actionBarNotes = false;
    private ZoneId dayZone = ZoneId.of("America/Detroit");
    private RateTable rates = new RateTable();
    // Hybrid modpack support: modded crops (Pam's HarvestCraft) whose
    // BlockData is not Ageable on Youer - maturity comes from the block
    // state string instead (see ModdedCrops). Config: jobs.modded-crops
    // + jobs.modded-crop-max-age.
    private java.util.Set<String> moddedCrops = java.util.Set.of();
    private int moddedCropMaxAge = 7;

    public JobsModule(ArgutusCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "jobs";
    }

    @Override
    public boolean enable() {
        if (plugin.getServer().getPluginManager().getPlugin("Vault") == null) {
            plugin.getLogger().warning("Jobs module: Vault plugin not found - jobs disabled. "
                    + "The rest of ArgutusCore is unaffected.");
            return false;
        }
        // Audit MED-12: the economy lookup is NOT one-shot. Vault being
        // up is not enough - the economy provider registers separately
        // and may land after this module enables. A missing provider at
        // enable no longer disables jobs for the session: the module
        // enables in deferred mode and economy() re-resolves the
        // provider on every payout path until one appears. Earnings
        // keep accumulating as pending in the book meanwhile and settle
        // once a provider is live; nothing is drained or lost while
        // deferred (see settlePlayer).
        economy = lookupEconomy();
        if (economy == null) {
            plugin.getLogger().warning("Jobs module: no Vault economy provider is registered "
                    + "yet (is an economy plugin like DivinityEconomy loaded?) - jobs enabled "
                    + "in deferred mode; payouts begin when a provider registers.");
        }
        spawnerKey = new NamespacedKey(plugin, "spawner_born");

        readConfig();
        playerFiles = plugin.players();
        trackerFile = new File(plugin.getDataFolder(), "placed-blocks.yml");
        loadLegacy();
        loadTracker();

        JobsMenus menus = new JobsMenus(this);
        plugin.getServer().getPluginManager().registerEvents(menus, plugin);
        JobsCommands commands = new JobsCommands(this, menus);
        if (plugin.getCommand("jobs") != null) {
            plugin.getCommand("jobs").setExecutor(commands);
            plugin.getCommand("jobs").setTabCompleter(commands);
        }
        plugin.getServer().getPluginManager().registerEvents(new JobsListener(this), plugin);

        long settleTicks = Math.max(1, plugin.getConfig().getInt("jobs.settle-seconds", 30)) * 20L;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::settleAll, settleTicks, settleTicks);
        long saveTicks = Math.max(10, plugin.getConfig().getInt("jobs.tracker-save-seconds", 300)) * 20L;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::saveAll, saveTicks, saveTicks);

        if (economy != null) {
            plugin.getLogger().info("Jobs module hooked Vault economy provider: "
                    + economy.getName() + " (" + Job.values().length + " jobs, daily cap "
                    + dailyCap + ", tracker holds " + tracker.size() + " placed blocks).");
        } else {
            plugin.getLogger().info("Jobs module enabled (deferred economy): "
                    + Job.values().length + " jobs, daily cap " + dailyCap
                    + ", tracker holds " + tracker.size() + " placed blocks.");
        }
        return true;
    }

    @Override
    public void disable() {
        // Settle what can be settled (only when a provider is live -
        // settlePlayer never drains without one), then persist records
        // and the tracker either way: in deferred mode there is nothing
        // to deposit, but the book and tracker must still reach disk.
        if (economy() != null) {
            settleAll();
        }
        saveAll();
    }

    @Override
    public void reload() {
        readConfig();
    }

    @Override
    public List<String> helpLines() {
        return List.of(
                "/jobs - your jobs, today's earnings vs the cap, banked XP",
                "/jobs menu - pick your jobs in the GUI (up to " + maxJobs + " at once)",
                "/jobs join <job> / /jobs leave <job> - change jobs (first pick is free; after that, one swap per day)",
                "/jobs swap <old> <new> - swap one job for another (your one daily change)",
                "/jobs confirm - lock in your initial job picks",
                "/jobs stats - lifetime actions and earnings per job",
                "Jobs: miner, woodcutter, digger, farmer, fisher, hunter");
    }

    // ------------------------------------------------------------ config

    private void readConfig() {
        maxJobs = plugin.getConfig().getInt("jobs.max-jobs", 3);
        List<Double> configured = plugin.getConfig().getDoubleList("jobs.multipliers");
        if (!configured.isEmpty()) multipliers = List.copyOf(configured);
        // jobs.change-cooldown-hours is retired (2026-11-28 ruling): the
        // rolling 24h change cooldown no longer exists and the key, if a
        // live config still carries it, is ignored.
        dailyCap = plugin.getConfig().getDouble("jobs.daily-cap", 1000);
        spawnerFraction = plugin.getConfig().getDouble("jobs.spawner-fraction", 0.10);
        spawnerBounty = plugin.getConfig().getDouble("jobs.spawner-bounty", 500);
        actionBarNotes = plugin.getConfig().getBoolean("jobs.action-bar-notes", false);
        String zoneName = plugin.getConfig().getString("jobs.day-zone", "America/Detroit");
        try {
            dayZone = ZoneId.of(zoneName);
        } catch (Exception e) {
            plugin.getLogger().warning("Jobs module: bad jobs.day-zone '" + zoneName
                    + "' - falling back to America/Detroit.");
            dayZone = ZoneId.of("America/Detroit");
        }
        RateTable table = new RateTable();
        ConfigurationSection ratesSection = plugin.getConfig().getConfigurationSection("jobs.rates");
        if (ratesSection != null) {
            for (String jobKey : ratesSection.getKeys(false)) {
                Job job = Job.byId(jobKey).orElse(null);
                ConfigurationSection jobSection = ratesSection.getConfigurationSection(jobKey);
                if (job == null || jobSection == null) continue;
                for (String key : jobSection.getKeys(false)) {
                    table.put(job, key, jobSection.getDouble(key));
                }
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

    // ------------------------------------------------------------ accessors

    public JobBook book() {
        return book;
    }

    public PlacedTracker tracker() {
        return tracker;
    }

    public RateTable rates() {
        return rates;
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

    public NamespacedKey spawnerKey() {
        return spawnerKey;
    }

    public int maxJobs() {
        return maxJobs;
    }

    public ArgutusCore plugin() {
        return plugin;
    }

    public double dailyCap() {
        return dailyCap;
    }

    public double spawnerFraction() {
        return spawnerFraction;
    }

    public double spawnerBounty() {
        return spawnerBounty;
    }

    public double multiplierFor(int joinedCount) {
        return JobBook.multiplier(joinedCount, multipliers);
    }

    public List<Double> multipliers() {
        return multipliers;
    }

    public LocalDate today() {
        return LocalDate.now(dayZone);
    }

    public String formatMoney(double amount) {
        Economy live = economy();
        return live != null ? live.format(amount) : String.format("$%.2f", amount);
    }

    /** One raw Vault services lookup; null when no provider is registered (yet). */
    private Economy lookupEconomy() {
        RegisteredServiceProvider<Economy> rsp =
                plugin.getServer().getServicesManager().getRegistration(Economy.class);
        return rsp != null ? rsp.getProvider() : null;
    }

    /**
     * The live Vault economy, re-resolved on every call while unset
     * (audit MED-12): a provider that registers after this module
     * enabled is picked up on the next payout path instead of payouts
     * staying dead for the session. Once resolved the provider is
     * cached - Vault registrations do not churn in practice.
     */
    public Economy economy() {
        if (economy == null) {
            economy = lookupEconomy();
            if (economy != null) {
                plugin.getLogger().info("Jobs module: Vault economy provider "
                        + economy.getName() + " registered after enable - payouts are live.");
            }
        }
        return economy;
    }

    // -------------------------------------------------------------- earning

    /** Registers (or clears, with null) the skills module's overflow handler. */
    public void setOverflowHandler(OverflowHandler handler) {
        this.overflowHandler = handler;
    }

    public void earn(Player player, Job job, double baseRate) {
        earn(player, job, baseRate, null);
    }

    /**
     * Records one earning action for a player. Silent by design; the only
     * feedback is an action-bar note when that config option is turned on
     * (default off - no payout spam, house rule).
     *
     * {@code actionKey} names the action (material / entity type) so the
     * skills module can price overflow XP from its own table when a
     * post-cap action routes there.
     */
    public void earn(Player player, Job job, double baseRate, String actionKey) {
        earnInternal(player, job, baseRate, actionKey);
    }

    /** The earn path itself, returning the split outcome (money vs overflow XP). */
    private JobBook.EarnOutcome earnInternal(Player player, Job job, double baseRate, String actionKey) {
        JobBook.EarnOutcome outcome = book.earn(
                player.getUniqueId(), job, baseRate, today(), dailyCap, multipliers);
        double xpForNote = outcome.xp();
        boolean routed = false;
        if (outcome.xp() > 0 && overflowHandler != null) {
            book.removeBankedXp(player.getUniqueId(), job.skillBucket(), outcome.xp());
            xpForNote = overflowHandler.onOverflow(player, job, actionKey, outcome.xp());
            routed = true;
        }
        if (actionBarNotes && (outcome.money() > 0 || xpForNote > 0)) {
            String note = outcome.money() > 0
                    ? "+" + formatMoney(outcome.money()) + " (" + job.displayName() + ")"
                    : "+" + trimNumber(xpForNote) + (routed ? " XP (" : " XP banked (") + job.displayName() + ")";
            player.sendActionBar(Component.text(note, NamedTextColor.GOLD));
        }
        return outcome;
    }

    // ------------------------------------------- cross-plugin counter API

    /**
     * CROSS-PLUGIN API (v1.7.1, audit A-1): earn through the shared Jobs
     * daily counter from another Argutus plugin. This is the exact same
     * discipline as every in-house earn - the player's joined-job
     * membership gate, the anti-multiclass multiplier (100/70/45), the
     * shared 1,000/day cap (ONE counter across all jobs and all
     * callers), and post-cap overflow routed to the job's skill bucket
     * as banked XP (converted live by the skills module when active).
     * The locked numbers are applied, never moved, by this API.
     *
     * <p>External plugins reach this reflectively, the house hook
     * pattern: {@code ArgutusCore#modules()} -> the module whose
     * {@code name()} is {@code "jobs"} -> this method.
     * {@code amount} is the pre-multiplier base amount, exactly like
     * {@link #earn(Player, Job, double, String)}; {@code actionKey}
     * names the action for overflow-XP pricing (may be null).
     *
     * @return the money actually paid (post-multiplier, capped at the
     *         day's remaining room); 0 when the player has not joined
     *         the job, the amount is non-positive, or the cap is full
     *         (in the cap case the overflow still banks as XP).
     */
    public double earnThroughDailyCounter(Player player, Job job, double amount, String actionKey) {
        if (player == null || job == null || amount <= 0) return 0;
        return earnInternal(player, job, amount, actionKey).money();
    }

    /**
     * String-job-id form of {@link #earnThroughDailyCounter(Player, Job, double, String)},
     * for reflective callers that cannot load the {@link Job} enum:
     * {@code jobId} is a {@link Job#id()} value ("miner", "farmer", ...).
     * An unknown id pays 0.
     */
    public double earnThroughDailyCounter(Player player, String jobId, double amount, String actionKey) {
        Job job = Job.byId(jobId).orElse(null);
        if (job == null) return 0;
        return earnThroughDailyCounter(player, job, amount, actionKey);
    }

    // -------------------------------------------------------------- settling

    /** Deposits every player's pending earnings into Vault. Main-thread task. */
    public void settleAll() {
        for (UUID id : List.copyOf(book.view().keySet())) {
            settlePlayer(id);
        }
        saveAll();
    }

    public void settlePlayer(UUID playerId) {
        // Resolve the provider BEFORE draining: with no provider live
        // the pending balance stays exactly where it is (audit MED-12
        // deferred mode). With a provider, the standing discipline is
        // unchanged - drain first, deposit, restore on failure.
        Economy live = economy();
        if (live == null) return;
        double amount = book.drainPending(playerId);
        if (amount <= 0) return;
        OfflinePlayer target = Bukkit.getOfflinePlayer(playerId);
        EconomyResponse response = live.depositPlayer(target, amount);
        if (response.type != EconomyResponse.ResponseType.SUCCESS) {
            book.restorePending(playerId, amount);
            plugin.getLogger().warning("Jobs module: Vault deposit of " + amount + " for "
                    + playerId + " failed (" + response.errorMessage + ") - kept as pending.");
        }
    }

    // ----------------------------------------------------------- persistence

    /**
     * Join-time load: reads the player's "jobs" section fresh from their
     * per-player file. When the section is absent but the retired jobs.yml
     * monolith held the player, the legacy record is imported instead -
     * and immediately persisted, so the import can never fire twice.
     */
    public void loadPlayer(UUID id) {
        if (book.has(id)) return;
        playerFiles.load(id);
        ConfigurationSection section = playerFiles.data(id).getConfigurationSection("jobs");
        JobBook.PlayerData data = section != null ? parsePlayer(section) : legacy.remove(id);
        if (data == null) data = new JobBook.PlayerData();
        book.loadPlayer(id, data);
        if (section == null) savePlayer(id);
    }

    /** Quit-time: settle pending pay, persist the record, drop it from memory. */
    public void onPlayerQuit(UUID id) {
        settlePlayer(id);
        savePlayer(id);
        book.evict(id);
    }

    /** Writes one loaded player's record into their per-player file. */
    public void savePlayer(UUID id) {
        JobBook.PlayerData data = book.view().get(id);
        if (data == null) return;
        YamlConfiguration yaml = playerFiles.data(id);
        yaml.set("jobs", null);
        writePlayer(yaml.createSection("jobs"), data);
        playerFiles.save(id);
    }

    /**
     * Saves every currently loaded (online) player's record plus the
     * placed-block tracker. Offline players' files are never touched -
     * that is what makes the shared players/ directory safe.
     */
    public void saveAll() {
        for (UUID id : List.copyOf(book.view().keySet())) {
            savePlayer(id);
        }
        saveTracker();
    }

    private void saveTracker() {
        if (trackerFile == null) return;
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("placed", new ArrayList<>(tracker.snapshot()));
        write(yaml, trackerFile);
    }

    private void loadTracker() {
        YamlConfiguration yaml = read(trackerFile);
        if (yaml != null) {
            tracker.load(yaml.getStringList("placed"));
        } else {
            // First run under the new storage: the tracker still lives in
            // the retired jobs.yml - carry it over.
            YamlConfiguration legacyYaml = read(legacyFile);
            if (legacyYaml != null) tracker.load(legacyYaml.getStringList("placed"));
        }
    }

    /** Parses the retired jobs.yml monolith once, for join-time import. */
    private void loadLegacy() {
        legacyFile = new File(plugin.getDataFolder(), "jobs.yml");
        YamlConfiguration yaml = read(legacyFile);
        if (yaml == null) return;
        ConfigurationSection players = yaml.getConfigurationSection("players");
        if (players == null) return;
        for (String uuidKey : players.getKeys(false)) {
            UUID uuid = parseUuid(uuidKey);
            ConfigurationSection section = players.getConfigurationSection(uuidKey);
            if (uuid == null || section == null) continue;
            legacy.put(uuid, parsePlayer(section));
        }
        if (!legacy.isEmpty()) {
            plugin.getLogger().info("Jobs module: " + legacy.size()
                    + " legacy record(s) in jobs.yml will import per-player on join.");
        }
    }

    private static JobBook.PlayerData parsePlayer(ConfigurationSection section) {
        Set<Job> jobs = EnumSet.noneOf(Job.class);
        for (String jobId : section.getStringList("jobs")) {
            Job.byId(jobId).ifPresent(jobs::add);
        }
        Map<String, Double> bankedXp = new HashMap<>();
        ConfigurationSection xpSection = section.getConfigurationSection("banked-xp");
        if (xpSection != null) {
            for (String bucket : xpSection.getKeys(false)) {
                bankedXp.put(bucket, xpSection.getDouble(bucket));
            }
        }
        Map<Job, Long> actions = new EnumMap<>(Job.class);
        ConfigurationSection actionsSection = section.getConfigurationSection("lifetime-actions");
        if (actionsSection != null) {
            for (String jobId : actionsSection.getKeys(false)) {
                Job.byId(jobId).ifPresent(job -> actions.put(job, actionsSection.getLong(jobId)));
            }
        }
        Map<Job, Double> earnings = new EnumMap<>(Job.class);
        ConfigurationSection earningsSection = section.getConfigurationSection("lifetime-earnings");
        if (earningsSection != null) {
            for (String jobId : earningsSection.getKeys(false)) {
                Job.byId(jobId).ifPresent(job -> earnings.put(job, earningsSection.getDouble(jobId)));
            }
        }
        LocalDate day = parseDate(section.getString("day"));
        LocalDate lastSwap = parseDate(section.getString("last-swap"));
        // Selection-commit latch (2026-11-28 model). Records written
        // before it existed carry no key: derive it - any player with a
        // job history under the old rules (jobs held, a recorded change,
        // or earnings) already made their selection and is committed;
        // only a truly fresh record starts in initial selection.
        boolean committed;
        if (section.contains("selection-committed")) {
            committed = section.getBoolean("selection-committed");
        } else {
            committed = !jobs.isEmpty()
                    || section.getLong("last-change") > 0
                    || section.getDouble("earned-today") > 0
                    || earnings.values().stream().anyMatch(v -> v > 0);
        }
        JobBook.PlayerData data = new JobBook.PlayerData();
        data.restore(jobs, committed, lastSwap, day,
                section.getDouble("earned-today"), section.getDouble("pending"),
                bankedXp, actions, earnings);
        return data;
    }

    private static LocalDate parseDate(String text) {
        if (text == null) return null;
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static void writePlayer(ConfigurationSection section, JobBook.PlayerData data) {
        List<String> jobIds = new ArrayList<>();
        for (Job job : data.jobs()) jobIds.add(job.id());
        section.set("jobs", jobIds);
        section.set("selection-committed", data.selectionCommitted());
        section.set("last-swap", data.lastSwapDate() != null ? data.lastSwapDate().toString() : null);
        section.set("day", data.day() != null ? data.day().toString() : null);
        section.set("earned-today", data.earnedToday());
        section.set("pending", data.pending());
        for (Map.Entry<String, Double> xp : data.bankedXp().entrySet()) {
            section.set("banked-xp." + xp.getKey(), xp.getValue());
        }
        for (Map.Entry<Job, Long> actions : data.lifetimeActions().entrySet()) {
            section.set("lifetime-actions." + actions.getKey().id(), actions.getValue());
        }
        for (Map.Entry<Job, Double> earnings : data.lifetimeEarnings().entrySet()) {
            section.set("lifetime-earnings." + earnings.getKey().id(), earnings.getValue());
        }
    }

    // -------------------------------------------------------------- yaml io

    private YamlConfiguration read(File file) {
        if (file == null || !file.exists()) return null;
        return YamlConfiguration.loadConfiguration(file);
    }

    private void write(YamlConfiguration yaml, File file) {
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save " + file.getName() + ": " + e.getMessage());
        }
    }

    private UUID parseUuid(String key) {
        try {
            return UUID.fromString(key);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static String trimNumber(double value) {
        return value == Math.rint(value) ? Long.toString(Math.round(value)) : String.format("%.2f", value);
    }
}
