package com.argutus.core.livestock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The 1.7.9 GUI-flow fix pass (audit S10): the Herd grid fits one
 * row per species up to its slot cap; species past the cap are
 * counted on the info tile instead of being silently truncated.
 * This pins the count the tile prints.
 */
class LivestockMenusFlowTest {

    @Test
    void nothingHiddenWhenEverythingFits() {
        assertEquals(0, LivestockMenus.hiddenSpecies(6, 6));
        assertEquals(0, LivestockMenus.hiddenSpecies(0, 0));
    }

    @Test
    void overflowIsCounted() {
        assertEquals(3, LivestockMenus.hiddenSpecies(48, 45));
        assertEquals(1, LivestockMenus.hiddenSpecies(46, 45));
    }

    @Test
    void neverNegative() {
        assertEquals(0, LivestockMenus.hiddenSpecies(2, 5));
    }
}
