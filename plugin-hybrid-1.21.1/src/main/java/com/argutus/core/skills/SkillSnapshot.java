package com.argutus.core.skills;

import java.util.Map;

/**
 * C-1 seam value carrier (v1.7.14, ArgutusMmo Ch.1): an immutable,
 * read-only snapshot of one player's six skill levels plus their
 * Combat perk values, as computed by {@link SkillsModule} at the
 * moment of the call.
 *
 * <p>Plain primitives only - no Bukkit types, no references to Core's
 * internal storage - so a reflective cross-plugin caller (the house
 * {@code ArgutusCore#modules()} pattern) can read every value without
 * loading Core internals, and nothing a caller does with a snapshot
 * can reach back into Core state: a record is immutable, and the
 * {@link #levels()} view is an unmodifiable copy made per call.
 * Later XP gains never move an already-taken snapshot.
 */
public record SkillSnapshot(
        int miningLevel,
        int woodcuttingLevel,
        int excavationLevel,
        int farmingLevel,
        int fishingLevel,
        int combatLevel,
        double combatDamageBonus,
        double combatKnockbackBonus) {

    /**
     * The six skill levels keyed by {@link Skill#id()} ("mining",
     * "woodcutting", "excavation", "farming", "fishing", "combat").
     * A fresh unmodifiable map on every call.
     */
    public Map<String, Integer> levels() {
        return Map.of(
                Skill.MINING.id(), miningLevel,
                Skill.WOODCUTTING.id(), woodcuttingLevel,
                Skill.EXCAVATION.id(), excavationLevel,
                Skill.FARMING.id(), farmingLevel,
                Skill.FISHING.id(), fishingLevel,
                Skill.COMBAT.id(), combatLevel);
    }

    /** The level of one skill by its {@link Skill#id()}; 0 for an unknown id. */
    public int level(String skillId) {
        if (skillId == null) return 0;
        return levels().getOrDefault(skillId.trim().toLowerCase(), 0);
    }
}
