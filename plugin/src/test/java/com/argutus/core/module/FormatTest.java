package com.argutus.core.module;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pins the display-format helpers unified into {@link Format} in
 * 1.7.13 (previously four identical copies each of trimNumber and
 * capitalize, verified byte-identical before the move). These are the
 * shapes every module's output relies on - whole numbers print whole,
 * fractions to two decimals, first-letter capitalization.
 */
class FormatTest {

    @Test
    void trimNumberPrintsWholeNumbersWhole() {
        assertEquals("0", Format.trimNumber(0));
        assertEquals("500", Format.trimNumber(500));
        assertEquals("-3", Format.trimNumber(-3));
        assertEquals("1000", Format.trimNumber(1000.0));
    }

    @Test
    void trimNumberPrintsFractionsToTwoDecimals() {
        assertEquals("2.50", Format.trimNumber(2.5));
        assertEquals("0.10", Format.trimNumber(0.1));
        assertEquals("2.57", Format.trimNumber(2.567));
    }

    @Test
    void capitalizeRaisesOnlyTheFirstLetter() {
        assertEquals("Miner", Format.capitalize("miner"));
        assertEquals("A", Format.capitalize("a"));
        assertEquals("Already", Format.capitalize("Already"));
        assertEquals("", Format.capitalize(""));
    }
}
