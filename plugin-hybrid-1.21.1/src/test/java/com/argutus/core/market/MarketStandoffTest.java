package com.argutus.core.market;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The ArgutusMarket stand-down: Core's legacy /market is registered
 * only while ArgutusMarket is absent; the moment it is installed,
 * the bare name (and the market) belongs to ArgutusMarket.
 */
class MarketStandoffTest {

    @Test
    void standsDownWhenArgutusMarketIsPresent() {
        assertTrue(MarketStandoff.shouldStandDown(true));
    }

    @Test
    void staysUpWhenArgutusMarketIsAbsent() {
        assertFalse(MarketStandoff.shouldStandDown(false));
    }

    @Test
    void looksUpTheArgutusMarketPluginByName() {
        assertEquals("ArgutusMarket", MarketStandoff.PLUGIN_NAME);
    }

    @Test
    void standDownMessageIsTheLoggedLine() {
        assertEquals("Market module standing down: ArgutusMarket is installed; "
                + "/market belongs to Argutus Market.", MarketStandoff.STAND_DOWN_MESSAGE);
    }
}
