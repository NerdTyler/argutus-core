package com.argutus.core.livestock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Audit B-2.1: egg pickup pays per egg actually taken - the stack size
 * minus what the pickup event leaves behind, floored at 0 - for both
 * money and XP. Before the fix a pickup EVENT paid a flat rate, so a
 * merged stack of 16 paid once whole, or up to 16x across partial
 * pickups (including eggs that were never provenance-laid).
 */
class EggPickupPayoutTest {

    private LivestockRates moneyRates() {
        LivestockRates rates = new LivestockRates();
        rates.put(LivestockRates.Activity.EGGS, "CHICKEN", 0.25);
        return rates;
    }

    private LivestockRates xpRates() {
        LivestockRates rates = new LivestockRates();
        rates.put(LivestockRates.Activity.EGGS, "CHICKEN", 2);
        return rates;
    }

    @Test
    void wholeStackPickupCountsEveryEgg() {
        assertEquals(16, LivestockListener.eggsTaken(16, 0));
        assertEquals(1, LivestockListener.eggsTaken(1, 0));
    }

    @Test
    void partialPickupCountsOnlyTheEggsTaken() {
        assertEquals(6, LivestockListener.eggsTaken(16, 10));
        assertEquals(3, LivestockListener.eggsTaken(4, 1));
    }

    @Test
    void nothingTakenCountsZeroAndRemainingNeverGoesNegative() {
        assertEquals(0, LivestockListener.eggsTaken(5, 5));
        assertEquals(0, LivestockListener.eggsTaken(3, 7)); // remaining > stack: floor at 0
        assertEquals(0, LivestockListener.eggsTaken(0, 0));
    }

    @Test
    void wholeStackPickupPaysNTimesTheRate() {
        int taken = LivestockListener.eggsTaken(16, 0);
        assertEquals(16 * 0.25, moneyRates().payout(LivestockRates.Activity.EGGS, "CHICKEN", taken));
        assertEquals(16 * 2.0, xpRates().payout(LivestockRates.Activity.EGGS, "CHICKEN", taken));
    }

    @Test
    void partialPickupPaysOnlyTheTakenCount() {
        int taken = LivestockListener.eggsTaken(16, 10);
        assertEquals(6 * 0.25, moneyRates().payout(LivestockRates.Activity.EGGS, "CHICKEN", taken));
        assertEquals(6 * 2.0, xpRates().payout(LivestockRates.Activity.EGGS, "CHICKEN", taken));
    }

    @Test
    void zeroTakenPaysNothing() {
        assertEquals(0.0, moneyRates().payout(LivestockRates.Activity.EGGS, "CHICKEN",
                LivestockListener.eggsTaken(5, 5)));
        assertEquals(0.0, moneyRates().payout(LivestockRates.Activity.EGGS, "CHICKEN", -3));
    }
}
