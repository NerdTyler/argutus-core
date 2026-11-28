package com.argutus.core.livestock;

import java.util.Map;
import java.util.TreeMap;

/**
 * Pure per-species herd tally (Phase 5 spec): how many of one player's
 * provenance animals are adults and how many are young. The module
 * feeds it from a scan of loaded entities; the text command and the
 * GUI panel both render from it, so the two surfaces can never
 * disagree. Bukkit-free and unit-tested.
 */
public class HerdBook {

    /** Adults and young of one species. */
    public record SpeciesCount(int adults, int young) {
        public int total() {
            return adults + young;
        }
    }

    private final Map<String, int[]> counts = new TreeMap<>();

    /** Records one observed animal of the species (entity type name). */
    public void add(String entityKey, boolean adult) {
        int[] pair = counts.computeIfAbsent(entityKey.toUpperCase(), k -> new int[2]);
        pair[adult ? 0 : 1]++;
    }

    public boolean isEmpty() {
        return counts.isEmpty();
    }

    /** Species name -> tally, in deterministic (alphabetical) order. */
    public Map<String, SpeciesCount> species() {
        Map<String, SpeciesCount> out = new TreeMap<>();
        for (Map.Entry<String, int[]> entry : counts.entrySet()) {
            out.put(entry.getKey(), new SpeciesCount(entry.getValue()[0], entry.getValue()[1]));
        }
        return out;
    }

    public int totalAnimals() {
        int total = 0;
        for (int[] pair : counts.values()) total += pair[0] + pair[1];
        return total;
    }

    public int totalSpecies() {
        return counts.size();
    }

    /** "COW" -> "Cow", "CAVE_SPIDER" -> "Cave Spider" - display form of an entity type name. */
    public static String display(String entityKey) {
        String[] parts = entityKey.toLowerCase().split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }
}
