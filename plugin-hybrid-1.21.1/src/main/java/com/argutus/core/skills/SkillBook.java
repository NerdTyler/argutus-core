package com.argutus.core.skills;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pure skills storage (no Bukkit types): lifetime XP totals per player per
 * skill. Levels are never stored - they are always derived from the total
 * via SkillMath, so a curve retune in config re-levels everyone cleanly.
 */
public class SkillBook {

    public static class PlayerData {
        private final Map<Skill, Double> xp = new EnumMap<>(Skill.class);

        public double xp(Skill skill) {
            return xp.getOrDefault(skill, 0.0);
        }

        public Map<Skill, Double> xp() {
            return xp;
        }

        void add(Skill skill, double amount) {
            if (amount > 0) xp.merge(skill, amount, Double::sum);
        }

        /** Replaces all state (used when loading persisted data). */
        void restore(Map<Skill, Double> loaded) {
            xp.clear();
            for (Map.Entry<Skill, Double> entry : loaded.entrySet()) {
                if (entry.getValue() != null && entry.getValue() > 0) {
                    xp.put(entry.getKey(), entry.getValue());
                }
            }
        }
    }

    private final Map<UUID, PlayerData> players = new HashMap<>();

    public PlayerData data(UUID player) {
        return players.computeIfAbsent(player, id -> new PlayerData());
    }

    public Map<UUID, PlayerData> view() {
        return players;
    }

    public void load(Map<UUID, PlayerData> loaded) {
        players.clear();
        players.putAll(loaded);
    }

    /** Loads one player's data (join-time per-player storage). */
    public void loadPlayer(UUID player, PlayerData data) {
        players.put(player, data);
    }

    /** Drops one player's data (quit-time, after it has been persisted). */
    public void evict(UUID player) {
        players.remove(player);
    }

    public boolean has(UUID player) {
        return players.containsKey(player);
    }

    public double xp(UUID player, Skill skill) {
        PlayerData data = players.get(player);
        return data == null ? 0.0 : data.xp(skill);
    }

    /** Adds XP to one skill. Non-positive amounts are ignored. */
    public void grant(UUID player, Skill skill, double amount) {
        if (amount > 0) data(player).add(skill, amount);
    }
}
