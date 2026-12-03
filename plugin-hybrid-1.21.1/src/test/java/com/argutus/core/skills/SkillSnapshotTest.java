package com.argutus.core.skills;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * C-1 seam (v1.7.14): the cross-plugin snapshot API on SkillsModule.
 * The module is constructed un-enabled (config defaults: curve base
 * 100 / growth 5, perk cap 50, combat damage 0.004/level, knockback
 * 0.002/level capped at 0.10), and XP is granted straight into its
 * book at exact level thresholds via SkillMath.
 */
class SkillSnapshotTest {

    /** Grants exactly enough lifetime XP to stand at the start of {@code level}. */
    private void grantToLevel(SkillsModule module, UUID id, Skill skill, int level) {
        module.book().grant(id, skill, SkillMath.totalXpForLevel(level, 100, 5));
    }

    @Test
    void snapshotReturnsActualLevelsAndCombatPerks() {
        SkillsModule module = new SkillsModule(null);
        UUID id = UUID.randomUUID();
        grantToLevel(module, id, Skill.MINING, 10);
        grantToLevel(module, id, Skill.WOODCUTTING, 3);
        grantToLevel(module, id, Skill.EXCAVATION, 7);
        grantToLevel(module, id, Skill.FARMING, 1);
        grantToLevel(module, id, Skill.FISHING, 12);
        grantToLevel(module, id, Skill.COMBAT, 20);

        SkillSnapshot snapshot = module.skillSnapshot(id);

        assertNotNull(snapshot);
        assertEquals(10, snapshot.miningLevel());
        assertEquals(3, snapshot.woodcuttingLevel());
        assertEquals(7, snapshot.excavationLevel());
        assertEquals(1, snapshot.farmingLevel());
        assertEquals(12, snapshot.fishingLevel());
        assertEquals(20, snapshot.combatLevel());
        // The snapshot agrees with the module's own accessors, and the
        // Combat perk values are the settled per-level math at cap 50:
        // damage 20 * 0.004, knockback 20 * 0.002.
        assertEquals(module.levelOf(id, Skill.MINING), snapshot.miningLevel());
        assertEquals(module.combatDamageBonus(id), snapshot.combatDamageBonus(), 1e-9);
        assertEquals(module.combatKnockbackBonus(id), snapshot.combatKnockbackBonus(), 1e-9);
        assertEquals(0.08, snapshot.combatDamageBonus(), 1e-9);
        assertEquals(0.04, snapshot.combatKnockbackBonus(), 1e-9);
        // The id-keyed level view carries the same six values.
        assertEquals(Map.of("mining", 10, "woodcutting", 3, "excavation", 7,
                "farming", 1, "fishing", 12, "combat", 20), snapshot.levels());
        assertEquals(20, snapshot.level("combat"));
        assertEquals(0, snapshot.level("cooking"));
    }

    @Test
    void unknownOrFreshPlayerGetsDefaultSnapshotNotNull() {
        SkillsModule module = new SkillsModule(null);

        SkillSnapshot snapshot = module.skillSnapshot(UUID.randomUUID());

        assertNotNull(snapshot);
        // Core levels start at 1: the default snapshot is every skill
        // at its starting level, Combat perks at starting-level values
        // (damage 1 * 0.004, knockback 1 * 0.002) - never null, never
        // an exception.
        assertEquals(1, snapshot.miningLevel());
        assertEquals(1, snapshot.woodcuttingLevel());
        assertEquals(1, snapshot.excavationLevel());
        assertEquals(1, snapshot.farmingLevel());
        assertEquals(1, snapshot.fishingLevel());
        assertEquals(1, snapshot.combatLevel());
        assertEquals(0.004, snapshot.combatDamageBonus(), 1e-9);
        assertEquals(0.002, snapshot.combatKnockbackBonus(), 1e-9);
        // A null id takes the same default path.
        assertEquals(snapshot, module.skillSnapshot(null));
    }

    @Test
    void snapshotIsACopyWithNoMutationPathBack() {
        SkillsModule module = new SkillsModule(null);
        UUID id = UUID.randomUUID();
        grantToLevel(module, id, Skill.COMBAT, 5);

        SkillSnapshot snapshot = module.skillSnapshot(id);

        // The levels view is unmodifiable, and the attempt changes
        // neither the snapshot nor Core state.
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.levels().put("combat", 99));
        assertEquals(5, snapshot.combatLevel());
        assertEquals(5, module.levelOf(id, Skill.COMBAT));
        // The carrier is a record of primitives only: no component can
        // hand a caller a mutable handle into Core.
        assertTrue(SkillSnapshot.class.isRecord());
        for (RecordComponent component : SkillSnapshot.class.getRecordComponents()) {
            assertTrue(component.getType().isPrimitive(),
                    component.getName() + " must be a primitive");
        }
        // Later XP gains never move an already-taken snapshot.
        module.book().grant(id, Skill.COMBAT,
                SkillMath.totalXpForLevel(10, 100, 5) - SkillMath.totalXpForLevel(5, 100, 5));
        assertEquals(5, snapshot.combatLevel());
        assertEquals(0.02, snapshot.combatDamageBonus(), 1e-9);
        assertEquals(10, module.skillSnapshot(id).combatLevel());
    }

    @Test
    void reflectiveResolutionShapeMatchesHouseHookPattern() throws Exception {
        // The sibling route: ArgutusCore#modules() -> the module named
        // "skills" -> getMethod("skillSnapshot", UUID) invoked
        // reflectively, with the result read reflectively too.
        SkillsModule module = new SkillsModule(null);
        assertEquals("skills", module.name());
        UUID id = UUID.randomUUID();
        grantToLevel(module, id, Skill.MINING, 4);

        Method seam = SkillsModule.class.getMethod("skillSnapshot", UUID.class);
        assertEquals(SkillSnapshot.class, seam.getReturnType());
        Object result = seam.invoke(module, id);
        assertNotNull(result);
        Method miningLevel = SkillSnapshot.class.getMethod("miningLevel");
        assertEquals(4, miningLevel.invoke(result));
        Method levels = SkillSnapshot.class.getMethod("levels");
        assertEquals(4, ((Map<?, ?>) levels.invoke(result)).get("mining"));
    }
}
