package com.argutus.core.jobs;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Anti-farm placed-block memory (no Bukkit types; keys are opaque strings
 * composed by the listener as "world;x;y;z"). A block a player placed pays
 * nothing when broken, which kills place-break loops. Anti-farming ONLY:
 * no history, no lookup commands, no rollback - Tyler cut the grief logger
 * deliberately, and this is not it.
 */
public class PlacedTracker {

    /**
     * Placeable produce (Tyler's ruling, 2026-11-25 20:18): crop blocks a
     * player can place in harvestable form. These ARE tracked, so breaking
     * your own placed melon pays nothing and grants no Farming XP. Only
     * the exact placed position is tracked - segments that grow above it
     * (cane, bamboo, cactus, kelp) are untracked and pay normally.
     *
     * Seed-planted crops (WHEAT, CARROTS, POTATOES, BEETROOTS, NETHER_WART,
     * COCOA, SWEET_BERRY_BUSH) are deliberately NOT here: they cannot be
     * placed in mature form, growth time + the maturity check is their
     * guard, and tracking them would zero out all legitimate Farmer income.
     * CARVED_PUMPKIN is not a crop - excluded.
     */
    public static final Set<String> PLACEABLE_PRODUCE = Set.of(
            "MELON", "PUMPKIN", "SUGAR_CANE", "BAMBOO", "CACTUS", "KELP", "KELP_PLANT");

    public static boolean isPlaceableProduce(String materialName) {
        return materialName != null && PLACEABLE_PRODUCE.contains(materialName.toUpperCase());
    }

    private final Set<String> placed = new HashSet<>();

    public static String key(String world, int x, int y, int z) {
        return world + ";" + x + ";" + y + ";" + z;
    }

    public void add(String key) {
        placed.add(key);
    }

    public boolean contains(String key) {
        return placed.contains(key);
    }

    /** Removes and reports whether the key was tracked (a broken block frees its slot). */
    public boolean remove(String key) {
        return placed.remove(key);
    }

    public int size() {
        return placed.size();
    }

    /** Snapshot for persistence. */
    public Set<String> snapshot() {
        return new HashSet<>(placed);
    }

    public void load(Collection<String> keys) {
        placed.clear();
        placed.addAll(keys);
    }
}
