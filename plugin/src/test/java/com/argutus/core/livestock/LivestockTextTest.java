package com.argutus.core.livestock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * FA-CORE-1 (1.7.8): the herd/status pair's not-a-Farmer datum is
 * ONE shared string. The text status prints LivestockText's line
 * and the GUI Herd view renders the same constant, judged by the
 * one LivestockModule.isFarmer computation - this pins the line
 * itself so neither leg can quietly reword its half.
 */
class LivestockTextTest {

    @Test
    void notFarmerLineIsTheSharedDatum() {
        assertEquals("You are not a Farmer - livestock XP still accrues, "
                + "but money needs /jobs join farmer.", LivestockText.NOT_FARMER_LINE);
    }
}
