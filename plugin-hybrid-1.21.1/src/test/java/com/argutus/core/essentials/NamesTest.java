package com.argutus.core.essentials;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NamesTest {

    @Test
    void nullAndBlankBecomeDefaultHome() {
        assertEquals("home", Names.normalize(null));
        assertEquals("home", Names.normalize(""));
        assertEquals("home", Names.normalize("   "));
    }

    @Test
    void normalizeLowercasesAndTrims() {
        assertEquals("base", Names.normalize("  BaSe "));
        assertEquals("my-home_2", Names.normalize("My-Home_2"));
    }

    @Test
    void strictNormalizeHasNoDefault() {
        assertEquals("", Names.normalizeStrict(null));
        assertEquals("", Names.normalizeStrict("  "));
        assertEquals("spawn", Names.normalizeStrict(" Spawn "));
    }

    @Test
    void validityRules() {
        assertTrue(Names.isValid("home"));
        assertTrue(Names.isValid("a"));
        assertTrue(Names.isValid("0123456789abcdef")); // exactly 16
        assertFalse(Names.isValid("0123456789abcdefg")); // 17
        assertFalse(Names.isValid(""));
        assertFalse(Names.isValid("has space"));
        assertFalse(Names.isValid("dot.name"));
        assertFalse(Names.isValid("UPPER")); // must be normalized first
        assertFalse(Names.isValid(null));
    }
}
