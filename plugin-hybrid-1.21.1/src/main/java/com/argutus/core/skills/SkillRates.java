package com.argutus.core.skills;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * Action -> XP tables, keyed by skill then by Bukkit enum name (material,
 * entity type), plus the excavation treasure weight table. String keys keep
 * the class Bukkit-free; the module fills it from config.yml, so tuning XP
 * never needs a recompile. Mirrors the jobs module's RateTable.
 */
public class SkillRates {

    private final Map<Skill, Map<String, Double>> xpTables = new EnumMap<>(Skill.class);
    private final Map<String, Integer> treasureWeights = new HashMap<>();

    public void put(Skill skill, String key, double xp) {
        xpTables.computeIfAbsent(skill, s -> new HashMap<>()).put(key.toUpperCase(), xp);
    }

    /** The skill that grants XP for this key, if any. Tables are disjoint by design. */
    public Optional<Skill> skillFor(String key) {
        for (Map.Entry<Skill, Map<String, Double>> entry : xpTables.entrySet()) {
            if (entry.getValue().containsKey(key.toUpperCase())) return Optional.of(entry.getKey());
        }
        return Optional.empty();
    }

    /** XP for a skill + key; 0 when the action grants none. */
    public double rate(Skill skill, String key) {
        Map<String, Double> table = xpTables.get(skill);
        if (table == null || key == null) return 0;
        return table.getOrDefault(key.toUpperCase(), 0.0);
    }

    public void putTreasure(String materialName, int weight) {
        if (weight > 0) treasureWeights.put(materialName.toUpperCase(), weight);
    }

    public Map<String, Integer> treasureWeights() {
        return treasureWeights;
    }

    /** Weighted pick from the treasure table; empty when the table is empty. */
    public Optional<String> pickTreasure(Random random) {
        int total = 0;
        for (int weight : treasureWeights.values()) total += weight;
        if (total <= 0) return Optional.empty();
        int roll = random.nextInt(total);
        for (Map.Entry<String, Integer> entry : treasureWeights.entrySet()) {
            roll -= entry.getValue();
            if (roll < 0) return Optional.of(entry.getKey());
        }
        return Optional.empty();
    }
}
