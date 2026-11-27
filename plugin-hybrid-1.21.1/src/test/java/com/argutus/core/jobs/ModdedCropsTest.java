package com.argutus.core.jobs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The modded-crop maturity fallback: Youer's BlockData for modded
 * blocks is not Ageable, so age comes from the state string. Pam's
 * HarvestCraft crops/fruits use age 0..7 like wheat (jar-verified).
 */
class ModdedCropsTest {

    @Test
    void parsesAgeFromModdedCropString() {
        assertEquals(7, ModdedCrops.ageOf("pamhc2crops:pamtomatocrop[age=7]"));
        assertEquals(0, ModdedCrops.ageOf("pamhc2crops:pamricecrop[age=0]"));
        assertEquals(3, ModdedCrops.ageOf("pamhc2trees:pamapple[age=3]"));
    }

    @Test
    void parsesAgeAmongOtherProperties() {
        assertEquals(5, ModdedCrops.ageOf("pamhc2crops:pamcorncrop[age=5,waterlogged=false]"));
        assertEquals(5, ModdedCrops.ageOf("pamhc2crops:pamcorncrop[waterlogged=false,age=5]"));
    }

    @Test
    void noAgePropertyIsMinusOne() {
        assertEquals(-1, ModdedCrops.ageOf("minecraft:melon"));
        assertEquals(-1, ModdedCrops.ageOf("minecraft:oak_log[axis=y]"));
        assertEquals(-1, ModdedCrops.ageOf("productivebees:oak_wood_nest"));
        assertEquals(-1, ModdedCrops.ageOf(null));
        assertEquals(-1, ModdedCrops.ageOf(""));
    }

    @Test
    void maturityNeedsAgeAtMax() {
        assertTrue(ModdedCrops.isMature("pamhc2crops:pamtomatocrop[age=7]", 7));
        assertFalse(ModdedCrops.isMature("pamhc2crops:pamtomatocrop[age=6]", 7));
        assertFalse(ModdedCrops.isMature("pamhc2crops:pamtomatocrop[age=0]", 7));
        // No age property at all: never "mature" through this path - the
        // placeable-produce set (melon, pumpkin, ...) must not be gated
        // by it. (Set membership is the listeners' job, not the helper's.)
        assertFalse(ModdedCrops.isMature("minecraft:melon", 7));
    }
}
