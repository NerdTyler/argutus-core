package com.argutus.core.jobs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tyler's ruling, 2026-11-25 20:18: the placed-block tracker covers the
 * placeable-produce subset - crops a player can place in harvestable form.
 * Seed-planted crops stay OUT (they cannot be placed mature; tracking them
 * would zero out all legitimate Farmer income).
 */
class PlacedProduceTest {

    @Test
    void placeableProduceIsTracked() {
        assertTrue(PlacedTracker.isPlaceableProduce("MELON"));
        assertTrue(PlacedTracker.isPlaceableProduce("PUMPKIN"));
        assertTrue(PlacedTracker.isPlaceableProduce("SUGAR_CANE"));
        assertTrue(PlacedTracker.isPlaceableProduce("BAMBOO"));
        assertTrue(PlacedTracker.isPlaceableProduce("CACTUS"));
        assertTrue(PlacedTracker.isPlaceableProduce("KELP"));
        assertTrue(PlacedTracker.isPlaceableProduce("KELP_PLANT"));
    }

    @Test
    void seedPlantedCropsAreNotTracked() {
        assertFalse(PlacedTracker.isPlaceableProduce("WHEAT"));
        assertFalse(PlacedTracker.isPlaceableProduce("CARROTS"));
        assertFalse(PlacedTracker.isPlaceableProduce("POTATOES"));
        assertFalse(PlacedTracker.isPlaceableProduce("BEETROOTS"));
        assertFalse(PlacedTracker.isPlaceableProduce("NETHER_WART"));
        assertFalse(PlacedTracker.isPlaceableProduce("COCOA"));
        assertFalse(PlacedTracker.isPlaceableProduce("SWEET_BERRY_BUSH"));
    }

    @Test
    void nonCropsAndEdgeCasesAreNotTracked() {
        assertFalse(PlacedTracker.isPlaceableProduce("CARVED_PUMPKIN")); // not a crop
        assertFalse(PlacedTracker.isPlaceableProduce("STONE"));
        assertFalse(PlacedTracker.isPlaceableProduce(""));
        assertFalse(PlacedTracker.isPlaceableProduce(null));
        assertTrue(PlacedTracker.isPlaceableProduce("melon")); // case-insensitive
    }
}
