package com.argutus.core.market;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Best-effort discovery of the materials DivinityEconomy trades, read
 * from DE's own data folder (its materials.yml). This list only decides
 * what the GUI displays and offers; every transaction still runs through
 * DE's own /buy and /sell commands, which remain the final arbiter of
 * what can be traded and at what price.
 *
 * Discovery is deliberately tolerant: any failure (DE absent, file
 * missing, nothing parseable) yields an empty list, and the GUI then
 * omits the buy view instead of inventing a catalogue.
 *
 * Key handling is split in two: this class normalizes and filters raw
 * YAML keys (pure, unit-tested), while the actual "is this a real item
 * material" verdict is injected as a resolver - on a live server that
 * is Bukkit's Material registry, which cannot initialize off-server.
 */
public final class DeMarket {

    private DeMarket() {
    }

    /** Live-server resolver: a normalized key to its Bukkit item
     *  material name, or null when it names no item material. */
    public static String resolveBukkitMaterial(String normalizedKey) {
        Material material = Material.matchMaterial(normalizedKey);
        return material != null && material.isItem() && !material.isAir()
                ? material.name()
                : null;
    }

    /**
     * Normalizes a raw YAML key to a candidate material name: trimmed,
     * namespace stripped ("minecraft:oak_log" -&gt; "OAK_LOG"), upper
     * case. Returns null for blank keys.
     */
    public static String normalizeKey(String key) {
        if (key == null) return null;
        String trimmed = key.trim();
        if (trimmed.isEmpty()) return null;
        int colon = trimmed.lastIndexOf(':');
        if (colon >= 0) trimmed = trimmed.substring(colon + 1);
        return trimmed.toUpperCase();
    }

    /**
     * Filters raw keys through the resolver: keys the resolver accepts
     * contribute their canonical name. Sorted, de-duplicated.
     */
    public static List<String> extractMaterialNames(Set<String> keys,
                                                    Function<String, String> resolver) {
        Set<String> names = new LinkedHashSet<>();
        if (keys != null) {
            for (String key : keys) {
                String candidate = normalizeKey(key);
                if (candidate == null) continue;
                String resolved = resolver.apply(candidate);
                if (resolved != null) names.add(resolved);
            }
        }
        List<String> sorted = new ArrayList<>(names);
        sorted.sort(String::compareTo);
        return sorted;
    }

    /** Discovers tradeable materials using the live Bukkit registry. */
    public static List<String> discover(File deDataFolder) {
        return discover(deDataFolder, DeMarket::resolveBukkitMaterial);
    }

    /**
     * Reads the tradeable material names from a DivinityEconomy data
     * folder. Looks for materials.yml (any case) and collects its
     * top-level keys, plus the keys of a nested "materials" section when
     * the file is wrapped in one. Empty list on any failure.
     */
    public static List<String> discover(File deDataFolder,
                                        Function<String, String> resolver) {
        if (deDataFolder == null || !deDataFolder.isDirectory()) return List.of();
        File file = findMaterialsFile(deDataFolder);
        if (file == null) return List.of();
        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            Set<String> keys = new LinkedHashSet<>(yaml.getKeys(false));
            if (yaml.isConfigurationSection("materials")) {
                keys.addAll(yaml.getConfigurationSection("materials").getKeys(false));
            }
            return extractMaterialNames(keys, resolver);
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private static File findMaterialsFile(File folder) {
        File direct = new File(folder, "materials.yml");
        if (direct.isFile()) return direct;
        File[] files = folder.listFiles();
        if (files != null) {
            for (File candidate : files) {
                if (candidate.isFile() && candidate.getName().equalsIgnoreCase("materials.yml")) {
                    return candidate;
                }
            }
        }
        return null;
    }
}
