package com.argutus.core.skills;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillMathTest {

    private static final double BASE = 100;
    private static final double GROWTH = 5;
    private static final int CAP = 50;

    // ------------------------------------------------------------ the curve

    @Test
    void firstLevelCostsTheBase() {
        assertEquals(100, SkillMath.xpToNext(1, BASE, GROWTH));
    }

    @Test
    void requirementsGrowQuadratically() {
        assertEquals(105, SkillMath.xpToNext(2, BASE, GROWTH));   // 100 + 5*1
        assertEquals(120, SkillMath.xpToNext(3, BASE, GROWTH));   // 100 + 5*4
        assertEquals(505, SkillMath.xpToNext(10, BASE, GROWTH));  // 100 + 5*81
        assertEquals(12105, SkillMath.xpToNext(50, BASE, GROWTH)); // 100 + 5*49^2
        assertTrue(SkillMath.xpToNext(30, BASE, GROWTH) > SkillMath.xpToNext(29, BASE, GROWTH));
    }

    @Test
    void totalXpForLevelIsTheCumulativeSum() {
        assertEquals(0, SkillMath.totalXpForLevel(1, BASE, GROWTH));
        assertEquals(100, SkillMath.totalXpForLevel(2, BASE, GROWTH));
        assertEquals(205, SkillMath.totalXpForLevel(3, BASE, GROWTH)); // 100 + 105
    }

    @Test
    void progressAtZeroIsLevelOne() {
        SkillMath.Progress progress = SkillMath.progress(0, BASE, GROWTH);
        assertEquals(1, progress.level());
        assertEquals(0, progress.xpIntoLevel());
        assertEquals(100, progress.xpToNext());
    }

    @Test
    void progressCrossesLevelBoundariesExactly() {
        SkillMath.Progress atBoundary = SkillMath.progress(100, BASE, GROWTH);
        assertEquals(2, atBoundary.level());
        assertEquals(0, atBoundary.xpIntoLevel());
        assertEquals(105, atBoundary.xpToNext());

        SkillMath.Progress midLevel = SkillMath.progress(150, BASE, GROWTH);
        assertEquals(2, midLevel.level());
        assertEquals(50, midLevel.xpIntoLevel());
    }

    @Test
    void levelsAreUncappedEvenPastThePerkCap() {
        double total50 = SkillMath.totalXpForLevel(50, BASE, GROWTH);
        assertEquals(50, SkillMath.levelFor(total50, BASE, GROWTH));
        double total80 = SkillMath.totalXpForLevel(80, BASE, GROWTH);
        assertEquals(80, SkillMath.levelFor(total80, BASE, GROWTH));
    }

    // --------------------------------------------------------- perk scaling

    @Test
    void perkLevelFreezesAtTheCap() {
        assertEquals(10, SkillMath.perkLevel(10, CAP));
        assertEquals(50, SkillMath.perkLevel(50, CAP));
        assertEquals(50, SkillMath.perkLevel(500, CAP));
    }

    @Test
    void perkChanceScalesToTheCapAndNoFurther() {
        assertEquals(0.05, SkillMath.perkChance(10, 0.005, CAP), 1e-9);
        assertEquals(0.25, SkillMath.perkChance(50, 0.005, CAP), 1e-9);
        assertEquals(0.25, SkillMath.perkChance(99, 0.005, CAP), 1e-9); // frozen past the cap
    }

    @Test
    void perkChanceNeverExceedsOne() {
        assertEquals(1.0, SkillMath.perkChance(50, 0.05, CAP), 1e-9);
    }

    @Test
    void knockbackFractionIsCappedByLevelAndByMax() {
        assertEquals(0.05, SkillMath.perkFraction(25, 0.002, CAP, 0.10), 1e-9);
        assertEquals(0.10, SkillMath.perkFraction(50, 0.002, CAP, 0.10), 1e-9);
        // Past the cap the level stops helping...
        assertEquals(0.10, SkillMath.perkFraction(120, 0.002, CAP, 0.10), 1e-9);
        // ...and the hard max wins even if per-level values are retuned hot.
        assertEquals(0.10, SkillMath.perkFraction(50, 0.01, CAP, 0.10), 1e-9);
    }

    @Test
    void combatDamageFractionScalesToTheCap() {
        assertEquals(0.20, SkillMath.perkFraction(50, 0.004, CAP, 1.0), 1e-9);
        assertEquals(0.20, SkillMath.perkFraction(75, 0.004, CAP, 1.0), 1e-9);
    }

    // ------------------------------------------------------------- overflow

    @Test
    void bankConversionAppliesTheRate() {
        assertEquals(200, SkillMath.convertBank(200, 1.0));
        assertEquals(100, SkillMath.convertBank(200, 0.5));
        assertEquals(0, SkillMath.convertBank(-50, 1.0)); // a negative bank converts to nothing
        assertEquals(0, SkillMath.convertBank(200, 0.0));
    }

    @Test
    void bonusXpMultipliesTheBase() {
        assertEquals(15, SkillMath.bonusXp(5, 3.0));
        assertEquals(3, SkillMath.bonusXp(1, 3.0));
        assertEquals(0, SkillMath.bonusXp(0, 3.0));
    }

    @Test
    void spawnerFractionAppliesAndClamps() {
        assertEquals(5, SkillMath.applyFraction(50, 0.10), 1e-9);
        assertEquals(50, SkillMath.applyFraction(50, 2.0), 1e-9);  // clamped to 1
        assertEquals(0, SkillMath.applyFraction(50, -0.5), 1e-9);  // clamped to 0
    }
}
