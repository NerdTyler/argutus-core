package com.argutus.core.storage;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Per-player progression documents: one YAML file per player
 * (players/&lt;uuid&gt;.yml in the plugin data folder) holding ONLY
 * cross-server state. The skills and jobs modules each own a top-level
 * section ("skills" / "jobs") of the shared document; per-world state
 * (placed-block tracker, /back, homes, warps) never lives here.
 *
 * Cross-server safety comes from the lifecycle, not from locking: a
 * player's document is loaded FRESH from disk when they join, and a file
 * is only ever written for a player who is currently loaded - which the
 * modules only do for players online on this server (on quit, on the
 * periodic save, on disable). An offline player's file is never touched,
 * so both servers can share one directory as long as a player is only
 * online in one place at a time.
 */
public class PlayerFiles {

    private final File dir;
    private final Logger logger;
    private final Map<UUID, YamlConfiguration> open = new HashMap<>();

    public PlayerFiles(File dir, Logger logger) {
        this.dir = dir;
        this.logger = logger;
    }

    public File dir() {
        return dir;
    }

    public File fileFor(UUID player) {
        return new File(dir, player + ".yml");
    }

    /** True when a document for the player exists on disk. */
    public boolean exists(UUID player) {
        return fileFor(player).exists();
    }

    /**
     * (Re)loads the player's document from disk, replacing any cached
     * copy. Called on join so a player always resumes from the newest
     * on-disk state - which, in a shared directory, may have been written
     * by the other server. Returns true when a file existed.
     */
    public boolean load(UUID player) {
        File file = fileFor(player);
        boolean existed = file.exists();
        open.put(player, existed ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration());
        return existed;
    }

    /** The player's document, loaded from disk on first access. */
    public YamlConfiguration data(UUID player) {
        YamlConfiguration yaml = open.get(player);
        if (yaml == null) {
            load(player);
            yaml = open.get(player);
        }
        return yaml;
    }

    public boolean isLoaded(UUID player) {
        return open.containsKey(player);
    }

    /** Players whose documents are currently held in memory. */
    public Set<UUID> loadedPlayers() {
        return Set.copyOf(open.keySet());
    }

    /** Writes the player's document to disk. No-op when not loaded. */
    public void save(UUID player) {
        YamlConfiguration yaml = open.get(player);
        if (yaml == null) return;
        File file = fileFor(player);
        try {
            if (!dir.exists() && !dir.mkdirs()) {
                logger.warning("ArgutusCore: could not create " + dir + " to save " + file.getName());
                return;
            }
            yaml.save(file);
        } catch (IOException e) {
            logger.warning("ArgutusCore: could not save " + file.getName() + ": " + e.getMessage());
        }
    }
}
