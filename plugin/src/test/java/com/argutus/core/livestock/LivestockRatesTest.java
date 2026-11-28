package com.argutus.core.livestock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rate-table resolution: own row beats DEFAULT, DEFAULT beats nothing. */
class LivestockRatesTest {

    private LivestockRates sample() {
        LivestockRates rates = new LivestockRates();
        rates.put(LivestockRates.Activity.SLAUGHTER, "COW", 2.00);
        rates.put(LivestockRates.Activity.SLAUGHTER, "DEFAULT", 1.00);
        rates.put(LivestockRates.Activity.BREED, "DEFAULT", 0.50);
        return rates;
    }

    @Test
    void ownRowBeatsDefault() {
        assertEquals(2.00, sample().rate(LivestockRates.Activity.SLAUGHTER, "COW"));
    }

    @Test
    void defaultRowCoversUnlistedSpecies() {
        assertEquals(1.00, sample().rate(LivestockRates.Activity.SLAUGHTER, "CAMEL"));
        assertEquals(0.50, sample().rate(LivestockRates.Activity.BREED, "PIG"));
    }

    @Test
    void unconfiguredActivityPaysNothing() {
        assertEquals(0.0, sample().rate(LivestockRates.Activity.MILK, "COW"));
        assertFalse(sample().pays(LivestockRates.Activity.MILK, "COW"));
    }

    @Test
    void keysAreCaseInsensitive() {
        assertEquals(2.00, sample().rate(LivestockRates.Activity.SLAUGHTER, "cow"));
        assertTrue(sample().pays(LivestockRates.Activity.SLAUGHTER, "Cow"));
    }

    @Test
    void zeroRateDoesNotPay() {
        LivestockRates rates = new LivestockRates();
        rates.put(LivestockRates.Activity.EGGS, "CHICKEN", 0.0);
        assertFalse(rates.pays(LivestockRates.Activity.EGGS, "CHICKEN"));
    }

    @Test
    void tableViewIsSortedAndComplete() {
        assertEquals(java.util.List.of("COW", "DEFAULT"),
                java.util.List.copyOf(sample().table(LivestockRates.Activity.SLAUGHTER).keySet()));
        assertTrue(sample().table(LivestockRates.Activity.RAISE).isEmpty());
    }

    @Test
    void activityIdsRoundTrip() {
        for (LivestockRates.Activity activity : LivestockRates.Activity.values()) {
            assertEquals(activity, LivestockRates.Activity.byId(activity.id()).orElseThrow());
        }
        assertTrue(LivestockRates.Activity.byId("nonsense").isEmpty());
    }
}
