package com.argutus.core.market;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DePricesTest {

    /** A resolver that answers from a fixed map and echoes its input
     *  for anything else - exactly what PlaceholderAPI does when a
     *  placeholder does not resolve. */
    private static Function<String, String> resolverFor(Map<String, String> answers) {
        return text -> answers.getOrDefault(text, text);
    }

    // ------------------------------------------------------------ placeholder shapes

    @Test
    void placeholderConstructionIsExact() {
        assertEquals("%de_raw_material_SValue_COARSE_DIRT_1%",
                DePrices.rawSellPlaceholder("COARSE_DIRT", 1));
        assertEquals("%de_raw_material_SValue_DIAMOND_64%",
                DePrices.rawSellPlaceholder("DIAMOND", 64));
        assertEquals("%de_raw_material_BValue_COARSE_DIRT_1%",
                DePrices.rawBuyPlaceholder("COARSE_DIRT", 1));
        assertEquals("%de_material_SValue_COARSE_DIRT_1%",
                DePrices.formattedSellPlaceholder("COARSE_DIRT", 1));
        assertEquals("%de_material_BValue_COARSE_DIRT_1%",
                DePrices.formattedBuyPlaceholder("COARSE_DIRT", 1));
    }

    // ------------------------------------------------------------ raw parsing

    @Test
    void parseRawValueAcceptsPlainAndFormattedNumbers() {
        assertEquals(Optional.of(12.5), DePrices.parseRawValue("12.5"));
        assertEquals(Optional.of(7.0), DePrices.parseRawValue(" 7 "));
        assertEquals(Optional.of(1234.56), DePrices.parseRawValue("1,234.56"));
        assertEquals(Optional.of(0.0), DePrices.parseRawValue("0"));
        assertEquals(Optional.of(3.25), DePrices.parseRawValue("$3.25"));
    }

    @Test
    void parseRawValueRejectsGarbageAndEchoes() {
        assertTrue(DePrices.parseRawValue(null).isEmpty());
        assertTrue(DePrices.parseRawValue("").isEmpty());
        assertTrue(DePrices.parseRawValue("   ").isEmpty());
        // An unresolved placeholder comes back as its own text.
        assertTrue(DePrices.parseRawValue("%de_raw_material_SValue_STONE_1%").isEmpty());
        assertTrue(DePrices.parseRawValue("not a number").isEmpty());
        assertTrue(DePrices.parseRawValue("-5").isEmpty());
        assertTrue(DePrices.parseRawValue("NaN").isEmpty());
        assertTrue(DePrices.parseRawValue("Infinity").isEmpty());
    }

    @Test
    void moneyFormatsWithSeparatorsAndTwoDecimals() {
        assertEquals("$1,234.50", DePrices.money(1234.5));
        assertEquals("$0.50", DePrices.money(0.5));
        assertEquals("$5.00", DePrices.money(5));
    }

    // ------------------------------------------------------------ resolution

    @Test
    void sellAndBuyValuesResolveThroughTheResolver() {
        DePrices prices = new DePrices(resolverFor(Map.of(
                "%de_raw_material_SValue_STONE_1%", "0.5",
                "%de_raw_material_SValue_STONE_10%", "5.0",
                "%de_raw_material_BValue_STONE_1%", "1.0")));
        assertEquals(Optional.of(0.5), prices.sellValue("STONE", 1));
        assertEquals(Optional.of(5.0), prices.sellValue("STONE", 10));
        assertEquals(Optional.of(1.0), prices.buyValue("STONE", 1));
        // Unknown to the resolver: echoed back, so no price.
        assertTrue(prices.sellValue("DIAMOND", 1).isEmpty());
    }

    @Test
    void nullResolverMeansNoPricesAnywhere() {
        // This is also the market.show-prices=false / no-PAPI path: the
        // module hands the GUI a resolver-less service.
        DePrices prices = new DePrices(null);
        assertFalse(prices.available());
        assertTrue(prices.sellValue("STONE", 1).isEmpty());
        assertTrue(prices.buyValue("STONE", 1).isEmpty());
        DePrices.Quote quote = prices.sellQuote("STONE", 10, 30);
        assertFalse(quote.hasAnyPrice());
        // The lore falls back to the plain 1.5.0 click lines.
        assertEquals(List.of(
                "Click: sell one stack (10)",
                "Shift-click: sell all 30"), DePrices.sellLines(quote, 10, 30));
    }

    @Test
    void resolverExceptionsYieldNoPrice() {
        DePrices prices = new DePrices(text -> {
            throw new IllegalStateException("boom");
        });
        assertTrue(prices.sellValue("STONE", 1).isEmpty());
        assertTrue(prices.sellDisplay("STONE", 1).isEmpty());
    }

    @Test
    void unusableRequestsNeverReachTheResolver() {
        DePrices prices = new DePrices(text -> {
            throw new AssertionError("resolver must not be called");
        });
        assertTrue(prices.sellValue(null, 1).isEmpty());
        assertTrue(prices.sellValue(" ", 1).isEmpty());
        assertTrue(prices.sellValue("STONE", 0).isEmpty());
    }

    // ------------------------------------------------------------ quotes and lore

    @Test
    void sellQuoteAndLoreWithPrices() {
        DePrices prices = new DePrices(resolverFor(Map.of(
                "%de_raw_material_SValue_OAK_LOG_1%", "0.25",
                "%de_raw_material_SValue_OAK_LOG_10%", "2.5",
                "%de_raw_material_SValue_OAK_LOG_30%", "7.5")));
        DePrices.Quote quote = prices.sellQuote("OAK_LOG", 10, 30);
        assertTrue(quote.hasAnyPrice());
        assertEquals(Optional.of(0.25), quote.unit());
        assertEquals(Optional.of(2.5), quote.clickTotal());
        assertEquals(Optional.of(7.5), quote.shiftTotal());
        assertEquals(List.of(
                "Sell price: $0.25 each",
                "Click: sell one stack (10) for $2.50",
                "Shift-click: sell all 30 for $7.50"),
                DePrices.sellLines(quote, 10, 30));
    }

    @Test
    void buyQuoteAndLoreWithPrices() {
        DePrices prices = new DePrices(resolverFor(Map.of(
                "%de_raw_material_BValue_IRON_INGOT_1%", "10",
                "%de_raw_material_BValue_IRON_INGOT_64%", "640")));
        DePrices.Quote quote = prices.buyQuote("IRON_INGOT", 64);
        assertTrue(quote.hasAnyPrice());
        assertEquals(List.of(
                "Buy price: $10.00 each",
                "Click: buy 1 for $10.00",
                "Shift-click: buy a stack (64) for $640.00"),
                DePrices.buyLines(quote, 64));
    }

    @Test
    void formattedStringIsTheDisplayFallbackWhenRawIsMissing() {
        // Raw placeholders echo (unresolved); the formatted one answers
        // with DE's own currency string. Display-only: no arithmetic.
        DePrices prices = new DePrices(resolverFor(Map.of(
                "%de_material_SValue_EMERALD_1%", "$42.00")));
        DePrices.Quote quote = prices.sellQuote("EMERALD", 5, 5);
        assertTrue(quote.unit().isEmpty());
        assertEquals(Optional.of("$42.00"), quote.unitDisplay());
        assertTrue(quote.hasAnyPrice());
        assertEquals(List.of(
                "Sell price: $42.00 each",
                "Click: sell one stack (5)",
                "Shift-click: sell all 5"),
                DePrices.sellLines(quote, 5, 5));
    }

    @Test
    void unresolvedFormattedStringIsNotDisplayed() {
        DePrices prices = new DePrices(resolverFor(Map.of()));
        assertTrue(prices.sellDisplay("STONE", 1).isEmpty());
        assertTrue(prices.buyDisplay("STONE", 1).isEmpty());
    }
}
