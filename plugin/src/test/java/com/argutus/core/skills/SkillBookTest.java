package com.argutus.core.skills;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SkillBookTest {

    @Test
    void grantAccumulatesPerSkillIndependently() {
        SkillBook book = new SkillBook();
        UUID player = UUID.randomUUID();
        book.grant(player, Skill.MINING, 40);
        book.grant(player, Skill.MINING, 60);
        book.grant(player, Skill.FISHING, 5);
        assertEquals(100, book.xp(player, Skill.MINING));
        assertEquals(5, book.xp(player, Skill.FISHING));
        assertEquals(0, book.xp(player, Skill.COMBAT));
    }

    @Test
    void grantIgnoresNonPositiveAmounts() {
        SkillBook book = new SkillBook();
        UUID player = UUID.randomUUID();
        book.grant(player, Skill.MINING, 0);
        book.grant(player, Skill.MINING, -25);
        assertEquals(0, book.xp(player, Skill.MINING));
    }

    @Test
    void playersAreIsolatedAndUnknownPlayersReadZero() {
        SkillBook book = new SkillBook();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        book.grant(alice, Skill.COMBAT, 500);
        assertEquals(500, book.xp(alice, Skill.COMBAT));
        assertEquals(0, book.xp(bob, Skill.COMBAT));
        assertEquals(0, book.xp(UUID.randomUUID(), Skill.MINING));
    }

    @Test
    void restoreRoundTripsPersistedTotals() {
        SkillBook book = new SkillBook();
        UUID player = UUID.randomUUID();
        Map<Skill, Double> saved = new EnumMap<>(Skill.class);
        saved.put(Skill.EXCAVATION, 123.5);
        saved.put(Skill.WOODCUTTING, 7.0);
        SkillBook.PlayerData data = new SkillBook.PlayerData();
        data.restore(saved);
        book.load(Map.of(player, data));
        assertEquals(123.5, book.xp(player, Skill.EXCAVATION));
        assertEquals(7.0, book.xp(player, Skill.WOODCUTTING));
        // Grants continue from the restored totals.
        book.grant(player, Skill.EXCAVATION, 1.5);
        assertEquals(125.0, book.xp(player, Skill.EXCAVATION));
    }

    @Test
    void bucketAliasesResolveToTheRightSkills() {
        // Phase 2 banks under job-activity names; Phase 3 skills rename two.
        assertEquals(Skill.EXCAVATION, Skill.fromBucket("digging").orElseThrow());
        assertEquals(Skill.COMBAT, Skill.fromBucket("hunting").orElseThrow());
        assertEquals(Skill.MINING, Skill.fromBucket("mining").orElseThrow());
        assertEquals(Skill.WOODCUTTING, Skill.fromBucket("woodcutting").orElseThrow());
        assertEquals(Skill.FARMING, Skill.fromBucket("farming").orElseThrow());
        assertEquals(Skill.FISHING, Skill.fromBucket("fishing").orElseThrow());
    }
}
