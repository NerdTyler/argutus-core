package com.argutus.core.livestock;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Audit B-4.2, against the BUNDLED config.yml defaults: breed/raise/
 * slaughter carry explicit rows only for true farm stock and no DEFAULT
 * fallback, so species whose feed costs nothing (bees on flowers,
 * turtles on seagrass, pandas on bamboo, ...) resolve to 0 on every
 * lifecycle activity - money and XP alike - while every intended farm
 * species resolves exactly as it did at 1.7.0.
 */
class LivestockDefaultRatesTest {

    private static final List<String> FARM_STOCK = List.of(
            "COW", "MOOSHROOM", "PIG", "SHEEP", "GOAT",
            "CHICKEN", "RABBIT", "HORSE", "DONKEY", "CAMEL");

    private static final List<String> ZERO_FEED_COST = List.of(
            "BEE", "TURTLE", "PANDA", "FOX", "WOLF", "CAT", "AXOLOTL", "SNIFFER", "ARMADILLO");

    private static final List<LivestockRates.Activity> LIFECYCLE = List.of(
            LivestockRates.Activity.BREED, LivestockRates.Activity.RAISE,
            LivestockRates.Activity.SLAUGHTER);

    /** Loads one bundled table ("livestock.rates" / "livestock.xp") the way LivestockModule.readRates does. */
    @SuppressWarnings("unchecked")
    private static LivestockRates bundled(String tableName) throws Exception {
        Map<String, Object> root;
        try (InputStream in = Files.newInputStream(Path.of("src/main/resources/config.yml"))) {
            root = new Yaml().load(in);
        }
        Map<String, Object> livestock = (Map<String, Object>) root.get("livestock");
        Map<String, Object> table = (Map<String, Object>) livestock.get(tableName);
        LivestockRates rates = new LivestockRates();
        for (Map.Entry<String, Object> activityEntry : table.entrySet()) {
            LivestockRates.Activity activity =
                    LivestockRates.Activity.byId(activityEntry.getKey()).orElseThrow();
            for (Map.Entry<String, Object> row : ((Map<String, Object>) activityEntry.getValue()).entrySet()) {
                rates.put(activity, row.getKey(), ((Number) row.getValue()).doubleValue());
            }
        }
        return rates;
    }

    @Test
    void zeroFeedCostSpeciesPayNothingAcrossTheLifecycle() throws Exception {
        for (String tableName : List.of("rates", "xp")) {
            LivestockRates rates = bundled(tableName);
            for (String species : ZERO_FEED_COST) {
                for (LivestockRates.Activity activity : LIFECYCLE) {
                    assertEquals(0.0, rates.rate(activity, species),
                            tableName + " " + activity + " " + species + " must pay 0");
                    assertFalse(rates.pays(activity, species));
                }
            }
        }
    }

    @Test
    void noDefaultRowRemainsOnLifecycleActivities() throws Exception {
        for (String tableName : List.of("rates", "xp")) {
            LivestockRates rates = bundled(tableName);
            for (LivestockRates.Activity activity : LIFECYCLE) {
                assertFalse(rates.table(activity).containsKey(LivestockRates.DEFAULT_KEY),
                        tableName + " " + activity + " must not carry a DEFAULT row");
            }
        }
    }

    @Test
    void farmStockMoneyUnchangedFrom170() throws Exception {
        LivestockRates money = bundled("rates");
        for (String species : FARM_STOCK) {
            assertEquals(0.50, money.rate(LivestockRates.Activity.BREED, species), "breed " + species);
            assertEquals(1.00, money.rate(LivestockRates.Activity.RAISE, species), "raise " + species);
        }
        assertEquals(2.00, money.rate(LivestockRates.Activity.SLAUGHTER, "COW"));
        assertEquals(2.00, money.rate(LivestockRates.Activity.SLAUGHTER, "MOOSHROOM"));
        assertEquals(2.00, money.rate(LivestockRates.Activity.SLAUGHTER, "HORSE"));
        assertEquals(2.00, money.rate(LivestockRates.Activity.SLAUGHTER, "CAMEL"));
        assertEquals(1.50, money.rate(LivestockRates.Activity.SLAUGHTER, "PIG"));
        assertEquals(1.50, money.rate(LivestockRates.Activity.SLAUGHTER, "SHEEP"));
        assertEquals(1.50, money.rate(LivestockRates.Activity.SLAUGHTER, "GOAT"));
        assertEquals(1.50, money.rate(LivestockRates.Activity.SLAUGHTER, "DONKEY"));
        assertEquals(0.75, money.rate(LivestockRates.Activity.SLAUGHTER, "CHICKEN"));
        assertEquals(0.75, money.rate(LivestockRates.Activity.SLAUGHTER, "RABBIT"));
        // Handler-gated activities are untouched.
        assertEquals(0.30, money.rate(LivestockRates.Activity.MILK, "COW"));
        assertEquals(0.30, money.rate(LivestockRates.Activity.SHEAR, "SHEEP"));
        assertEquals(0.25, money.rate(LivestockRates.Activity.EGGS, "CHICKEN"));
    }

    @Test
    void farmStockXpUnchangedFrom170() throws Exception {
        LivestockRates xp = bundled("xp");
        for (String species : FARM_STOCK) {
            assertEquals(6.0, xp.rate(LivestockRates.Activity.BREED, species), "breed xp " + species);
            assertEquals(10.0, xp.rate(LivestockRates.Activity.RAISE, species), "raise xp " + species);
        }
        assertEquals(8.0, xp.rate(LivestockRates.Activity.SLAUGHTER, "COW"));
        assertEquals(6.0, xp.rate(LivestockRates.Activity.SLAUGHTER, "PIG"));
        assertEquals(4.0, xp.rate(LivestockRates.Activity.SLAUGHTER, "CHICKEN"));
        assertEquals(3.0, xp.rate(LivestockRates.Activity.MILK, "COW"));
        assertEquals(3.0, xp.rate(LivestockRates.Activity.SHEAR, "SHEEP"));
        assertEquals(2.0, xp.rate(LivestockRates.Activity.EGGS, "CHICKEN"));
    }
}
