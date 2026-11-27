package com.argutus.core.skills;

/**
 * Pure skills math (no Bukkit types): the Diablo-style XP curve, perk
 * scaling with the level-50 power cap, overflow conversion, and XP
 * fractions. Everything here is unit-testable and driven by config values
 * passed in by the module.
 *
 * Curve: XP to advance from level L to L+1 is base + growth * (L-1)^2.
 * Early levels are fast, the climb steepens quadratically, and levels are
 * uncapped - but perk power only ever scales to the cap level (default
 * 50); past that, levels are standing only (Phase 3 spec, Decision 4).
 */
public final class SkillMath {

    /** Level progress: current level, XP earned into it, XP needed to leave it. */
    public record Progress(int level, double xpIntoLevel, double xpToNext) {
    }

    private SkillMath() {
    }

    /** XP required to advance from {@code level} to {@code level + 1}. */
    public static double xpToNext(int level, double base, double growth) {
        int steps = Math.max(0, level - 1);
        return base + growth * steps * steps;
    }

    /** Total XP required to stand at the start of {@code level} (level 1 = 0). */
    public static double totalXpForLevel(int level, double base, double growth) {
        double total = 0;
        for (int l = 1; l < level; l++) {
            total += xpToNext(l, base, growth);
        }
        return total;
    }

    /** Level + progress for a lifetime XP total. Levels are uncapped. */
    public static Progress progress(double totalXp, double base, double growth) {
        double remaining = Math.max(0, totalXp);
        int level = 1;
        while (true) {
            double need = xpToNext(level, base, growth);
            if (remaining < need) {
                return new Progress(level, remaining, need);
            }
            remaining -= need;
            level++;
        }
    }

    public static int levelFor(double totalXp, double base, double growth) {
        return progress(totalXp, base, growth).level();
    }

    /** The level used for perk power: the real level, clamped to the power cap. */
    public static int perkLevel(int level, int capLevel) {
        return Math.min(Math.max(0, level), Math.max(0, capLevel));
    }

    /** A chance (0..1) scaling per perk level, frozen at the power cap. */
    public static double perkChance(int level, double perLevel, int capLevel) {
        return Math.min(1.0, Math.max(0.0, perkLevel(level, capLevel) * perLevel));
    }

    /** A fractional bonus scaling per perk level, frozen at the cap and at {@code max}. */
    public static double perkFraction(int level, double perLevel, int capLevel, double max) {
        return Math.min(Math.max(0.0, max), Math.max(0.0, perkLevel(level, capLevel) * perLevel));
    }

    /** Converts a Phase 2 banked overflow balance into skill XP at the conversion rate. */
    public static double convertBank(double banked, double conversionRate) {
        return Math.max(0, banked) * Math.max(0, conversionRate);
    }

    /** Live overflow award: the action's base XP at the bonus multiplier. */
    public static double bonusXp(double baseXp, double bonusMultiplier) {
        return Math.max(0, baseXp) * Math.max(0, bonusMultiplier);
    }

    /** Applies a fraction (clamped to 0..1) to an XP amount - e.g. spawner-born mobs. */
    public static double applyFraction(double xp, double fraction) {
        double clamped = Math.min(1.0, Math.max(0.0, fraction));
        return Math.max(0, xp) * clamped;
    }
}
