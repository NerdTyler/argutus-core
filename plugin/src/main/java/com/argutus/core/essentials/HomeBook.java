package com.argutus.core.essentials;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure home storage + limit logic (no Bukkit types). The module persists this
 * book to homes.yml and reads it back on enable.
 */
public class HomeBook {

    public enum SetResult {ADDED, UPDATED, LIMIT_REACHED, INVALID_NAME}

    private final Map<UUID, Map<String, LocationData>> homes = new HashMap<>();

    /**
     * Adds or replaces a home. Replacing an existing home never counts against
     * the limit; a negative limit means unlimited.
     */
    public SetResult setHome(UUID player, String rawName, LocationData location, int limit) {
        String name = Names.normalize(rawName);
        if (!Names.isValid(name)) return SetResult.INVALID_NAME;
        Map<String, LocationData> mine = homes.computeIfAbsent(player, k -> new LinkedHashMap<>());
        boolean exists = mine.containsKey(name);
        if (!exists && limit >= 0 && mine.size() >= limit) return SetResult.LIMIT_REACHED;
        mine.put(name, location);
        return exists ? SetResult.UPDATED : SetResult.ADDED;
    }

    public Optional<LocationData> getHome(UUID player, String rawName) {
        Map<String, LocationData> mine = homes.get(player);
        if (mine == null) return Optional.empty();
        return Optional.ofNullable(mine.get(Names.normalize(rawName)));
    }

    public boolean removeHome(UUID player, String rawName) {
        Map<String, LocationData> mine = homes.get(player);
        if (mine == null) return false;
        boolean removed = mine.remove(Names.normalize(rawName)) != null;
        if (mine.isEmpty()) homes.remove(player);
        return removed;
    }

    /** Sorted home names for a player (empty list when they have none). */
    public List<String> homeNames(UUID player) {
        Map<String, LocationData> mine = homes.get(player);
        if (mine == null) return List.of();
        List<String> names = new ArrayList<>(mine.keySet());
        Collections.sort(names);
        return names;
    }

    public int count(UUID player) {
        Map<String, LocationData> mine = homes.get(player);
        return mine == null ? 0 : mine.size();
    }

    /** Live view for the persistence layer. */
    public Map<UUID, Map<String, LocationData>> view() {
        return homes;
    }

    /** Replaces all contents (used when loading from disk). */
    public void load(Map<UUID, Map<String, LocationData>> data) {
        homes.clear();
        data.forEach((uuid, map) -> homes.put(uuid, new LinkedHashMap<>(map)));
    }
}
