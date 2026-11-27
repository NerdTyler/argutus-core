package com.argutus.core.market;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarketMathTest {

    // ------------------------------------------------------------ pagination

    @Test
    void pageCountRoundsUp() {
        assertEquals(0, MarketMath.pageCount(0));
        assertEquals(1, MarketMath.pageCount(1));
        assertEquals(1, MarketMath.pageCount(45));
        assertEquals(2, MarketMath.pageCount(46));
        assertEquals(2, MarketMath.pageCount(90));
        assertEquals(3, MarketMath.pageCount(91));
    }

    @Test
    void clampPageStaysInRange() {
        assertEquals(0, MarketMath.clampPage(0, 0));
        assertEquals(0, MarketMath.clampPage(5, 0));
        assertEquals(0, MarketMath.clampPage(-3, 100));
        assertEquals(1, MarketMath.clampPage(1, 100));
        assertEquals(2, MarketMath.clampPage(99, 100));
    }

    @Test
    void pageWindowsCoverTheList() {
        assertEquals(0, MarketMath.pageStart(0));
        assertEquals(45, MarketMath.pageStart(1));
        assertEquals(45, MarketMath.pageEnd(0, 100));
        assertEquals(90, MarketMath.pageEnd(1, 100));
        assertEquals(100, MarketMath.pageEnd(2, 100));
        assertEquals(0, MarketMath.pageEnd(0, 0));
    }

    // ------------------------------------------------------------ aggregation

    @Test
    void aggregateMergesSortsAndSums() {
        List<MarketMath.InventoryLine> lines = MarketMath.aggregate(List.of(
                new MarketMath.StackLine("STONE", 20),
                new MarketMath.StackLine("DIAMOND", 3),
                new MarketMath.StackLine("STONE", 12),
                new MarketMath.StackLine("OAK_LOG", 64)));
        assertEquals(List.of(
                new MarketMath.InventoryLine("DIAMOND", 3),
                new MarketMath.InventoryLine("OAK_LOG", 64),
                new MarketMath.InventoryLine("STONE", 32)), lines);
    }

    @Test
    void aggregateSkipsJunk() {
        List<MarketMath.InventoryLine> lines = MarketMath.aggregate(List.of(
                new MarketMath.StackLine("STONE", 0),
                new MarketMath.StackLine("DIRT", -5),
                new MarketMath.StackLine(" ", 10),
                new MarketMath.StackLine("COBBLESTONE", 7)));
        assertEquals(List.of(new MarketMath.InventoryLine("COBBLESTONE", 7)), lines);
        assertTrue(MarketMath.aggregate(null).isEmpty());
        assertTrue(MarketMath.aggregate(List.of()).isEmpty());
    }

    // ------------------------------------------------------------ click amounts

    @Test
    void sellAmountsRespectStackAndTotal() {
        assertEquals(64, MarketMath.sellStackAmount(100, 64));
        assertEquals(30, MarketMath.sellStackAmount(30, 64));
        assertEquals(16, MarketMath.sellStackAmount(16, 16));
        assertEquals(0, MarketMath.sellStackAmount(0, 64));
        assertEquals(100, MarketMath.sellAllAmount(100));
        assertEquals(0, MarketMath.sellAllAmount(-1));
    }

    @Test
    void buyAmountsAreOneOrAStack() {
        assertEquals(1, MarketMath.buyAmount(false, 64));
        assertEquals(64, MarketMath.buyAmount(true, 64));
        assertEquals(16, MarketMath.buyAmount(true, 16));
        assertEquals(1, MarketMath.buyAmount(true, 0));
    }

    @Test
    void displayAmountCapsAtSixtyFour() {
        assertEquals(1, MarketMath.displayAmount(0));
        assertEquals(5, MarketMath.displayAmount(5));
        assertEquals(64, MarketMath.displayAmount(64));
        assertEquals(64, MarketMath.displayAmount(230));
    }

    // ------------------------------------------------------------ display text

    @Test
    void prettyNameTitleCasesWords() {
        assertEquals("Diamond Sword", MarketMath.prettyName("DIAMOND_SWORD"));
        assertEquals("Stone", MarketMath.prettyName("STONE"));
        assertEquals("Oak Log", MarketMath.prettyName("oak_log"));
        assertEquals("", MarketMath.prettyName(""));
        assertEquals("", MarketMath.prettyName(null));
    }
}
