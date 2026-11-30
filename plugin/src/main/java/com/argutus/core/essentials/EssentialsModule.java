package com.argutus.core.essentials;

import com.argutus.core.ArgutusCore;
import com.argutus.core.module.CoreModule;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Essentials module state and YAML persistence. Files in the plugin data
 * folder: homes.yml (per-player homes), warps.yml (global warps + spawn),
 * playerdata.yml (per-player /back locations). Everything is saved on change
 * and again on disable.
 */
public class EssentialsModule implements CoreModule {

    private final ArgutusCore plugin;

    private final HomeBook homeBook = new HomeBook();
    private final TpaBook tpaBook = new TpaBook();
    private final Map<String, LocationData> warps = new TreeMap<>();
    private LocationData spawn;
    private final Map<UUID, LocationData> backLocations = new HashMap<>();
    private final Map<UUID, UUID> msgPartners = new HashMap<>();
    private final Set<UUID> afkPlayers = ConcurrentHashMap.newKeySet();

    private File homesFile;
    private File warpsFile;
    private File playerDataFile;

    /** The GUI menus, kept so commands can refresh an open hub (1.7.9). */
    private EssentialsMenus menus;

    public EssentialsModule(ArgutusCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "essentials";
    }

    @Override
    public boolean enable() {
        File folder = plugin.getDataFolder();
        homesFile = new File(folder, "homes.yml");
        warpsFile = new File(folder, "warps.yml");
        playerDataFile = new File(folder, "playerdata.yml");
        loadAll();

        EssentialsCommands commands = new EssentialsCommands(plugin, this);
        for (String name : new String[]{"sethome", "home", "delhome", "homes",
                "tpa", "tpaccept", "tpdeny", "tpacancel", "spawn", "setspawn",
                "warp", "warps", "setwarp", "delwarp", "back", "msg", "r", "afk"}) {
            if (plugin.getCommand(name) != null) {
                plugin.getCommand(name).setExecutor(commands);
                plugin.getCommand(name).setTabCompleter(commands);
            }
        }
        // The GUI leg (1.7.5): /essentials opens the menu whose every
        // action dispatches the commands above as the player.
        com.argutus.core.module.ChatPrompt prompt = new com.argutus.core.module.ChatPrompt(plugin);
        menus = new EssentialsMenus(plugin, this, prompt);
        plugin.getServer().getPluginManager().registerEvents(menus, plugin);
        plugin.getServer().getPluginManager().registerEvents(prompt, plugin);
        if (plugin.getCommand("essentials") != null) {
            EssentialsOpener opener = new EssentialsOpener(menus);
            plugin.getCommand("essentials").setExecutor(opener);
            plugin.getCommand("essentials").setTabCompleter(opener);
        }
        plugin.getServer().getPluginManager().registerEvents(new EssentialsListener(this), plugin);
        return true;
    }

    @Override
    public String menuCommand() {
        return "essentials";
    }

    @Override
    public java.util.List<String> helpLines() {
        return java.util.List.of(
                "/essentials - open the essentials GUI (homes, warps, tpa, messages, afk)",
                "/sethome [name] - set a home (limit in config)",
                "/home [name] - teleport to a home",
                "/delhome [name] - delete a home",
                "/homes - list your homes",
                "/tpa <player> - request to teleport to a player",
                "/tpaccept, /tpdeny - answer a teleport request",
                "/tpacancel - cancel your outgoing request",
                "/spawn - teleport to spawn",
                "/warp <name>, /warps - teleport to / list warps",
                "/back - return to your previous location (or death point)",
                "/msg <player> <message> - private message (/r to reply)",
                "/afk - toggle AFK",
                "Admin: /setspawn, /setwarp <name>, /delwarp <name> (also the hub's Admin section)");
    }

    @Override
    public void disable() {
        saveAll();
    }

    // ------------------------------------------------------------- accessors

    /** The GUI menus (null before enable), for open-hub refreshes. */
    public EssentialsMenus menus() {
        return menus;
    }

    public HomeBook homes() {
        return homeBook;
    }

    public TpaBook tpa() {
        return tpaBook;
    }

    public Map<String, LocationData> warps() {
        return warps;
    }

    public LocationData spawn() {
        return spawn;
    }

    public void setSpawn(LocationData spawn) {
        this.spawn = spawn;
        saveWarps();
    }

    public LocationData backLocation(UUID player) {
        return backLocations.get(player);
    }

    public void setBackLocation(UUID player, LocationData location) {
        if (location == null) {
            backLocations.remove(player);
        } else {
            backLocations.put(player, location);
        }
        savePlayerData();
    }

    public UUID msgPartner(UUID player) {
        return msgPartners.get(player);
    }

    public void setMsgPartners(UUID a, UUID b) {
        msgPartners.put(a, b);
        msgPartners.put(b, a);
    }

    public boolean isAfk(UUID player) {
        return afkPlayers.contains(player);
    }

    public boolean toggleAfk(UUID player) {
        if (afkPlayers.remove(player)) return false;
        afkPlayers.add(player);
        return true;
    }

    public void clearAfk(UUID player) {
        afkPlayers.remove(player);
    }

    public void onPlayerQuit(UUID player) {
        tpaBook.clearPlayer(player);
        afkPlayers.remove(player);
    }

    // ----------------------------------------------------------- persistence

    public void loadAll() {
        loadHomes();
        loadWarps();
        loadPlayerData();
    }

    public void saveAll() {
        saveHomes();
        saveWarps();
        savePlayerData();
    }

    public void saveHomes() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, Map<String, LocationData>> entry : homeBook.view().entrySet()) {
            for (Map.Entry<String, LocationData> home : entry.getValue().entrySet()) {
                writeLocation(yaml, "players." + entry.getKey() + "." + home.getKey(), home.getValue());
            }
        }
        write(yaml, homesFile);
    }

    public void saveWarps() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<String, LocationData> warp : warps.entrySet()) {
            writeLocation(yaml, "warps." + warp.getKey(), warp.getValue());
        }
        if (spawn != null) writeLocation(yaml, "spawn", spawn);
        write(yaml, warpsFile);
    }

    public void savePlayerData() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, LocationData> entry : backLocations.entrySet()) {
            writeLocation(yaml, "players." + entry.getKey() + ".back", entry.getValue());
        }
        write(yaml, playerDataFile);
    }

    private void loadHomes() {
        Map<UUID, Map<String, LocationData>> loaded = new HashMap<>();
        YamlConfiguration yaml = read(homesFile);
        ConfigurationSection players = yaml != null ? yaml.getConfigurationSection("players") : null;
        if (players != null) {
            for (String uuidKey : players.getKeys(false)) {
                UUID uuid = parseUuid(uuidKey);
                ConfigurationSection section = players.getConfigurationSection(uuidKey);
                if (uuid == null || section == null) continue;
                Map<String, LocationData> mine = new LinkedHashMap<>();
                for (String homeName : section.getKeys(false)) {
                    LocationData location = readLocation(section.getConfigurationSection(homeName));
                    if (location != null) mine.put(homeName, location);
                }
                if (!mine.isEmpty()) loaded.put(uuid, mine);
            }
        }
        homeBook.load(loaded);
    }

    private void loadWarps() {
        warps.clear();
        spawn = null;
        YamlConfiguration yaml = read(warpsFile);
        if (yaml == null) return;
        ConfigurationSection section = yaml.getConfigurationSection("warps");
        if (section != null) {
            for (String warpName : section.getKeys(false)) {
                LocationData location = readLocation(section.getConfigurationSection(warpName));
                if (location != null) warps.put(warpName, location);
            }
        }
        spawn = readLocation(yaml.getConfigurationSection("spawn"));
    }

    private void loadPlayerData() {
        backLocations.clear();
        YamlConfiguration yaml = read(playerDataFile);
        ConfigurationSection players = yaml != null ? yaml.getConfigurationSection("players") : null;
        if (players == null) return;
        for (String uuidKey : players.getKeys(false)) {
            UUID uuid = parseUuid(uuidKey);
            ConfigurationSection section = players.getConfigurationSection(uuidKey);
            if (uuid == null || section == null) continue;
            LocationData back = readLocation(section.getConfigurationSection("back"));
            if (back != null) backLocations.put(uuid, back);
        }
    }

    // -------------------------------------------------------------- yaml io

    private void writeLocation(YamlConfiguration yaml, String path, LocationData location) {
        for (Map.Entry<String, Object> field : location.toMap().entrySet()) {
            yaml.set(path + "." + field.getKey(), field.getValue());
        }
    }

    private LocationData readLocation(ConfigurationSection section) {
        if (section == null) return null;
        Map<String, Object> map = new HashMap<>();
        for (String key : section.getKeys(false)) {
            map.put(key, section.get(key));
        }
        return LocationData.fromMap(map);
    }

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
}
