package com.argutus.core.essentials;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The 1.7.12 shipped-code audit fix (N1): the Essentials hub's
 * sethome prompt used to dispatch the raw chat answer, and the
 * text handler read only its first token - "my home" silently
 * became a home named "my". The prompt now decides through the
 * pure {@link EssentialsMenus#setHomeCommand}: the answer must
 * satisfy the Names rule as a whole or it is refused with the
 * reason, exactly as the sibling setwarp prompt already did.
 * The text leg refuses extra tokens with the same message, so
 * both legs treat a multi-word name identically.
 */
class EssentialsMenusFlowTest {

    @Test
    void aMultiWordAnswerIsRefusedNotTruncated() {
        assertNull(EssentialsMenus.setHomeCommand("my home"));
        assertNull(EssentialsMenus.setHomeCommand("my  home base"));
    }

    @Test
    void aValidNameDispatchesNormalized() {
        assertEquals("sethome base", EssentialsMenus.setHomeCommand("base"));
        assertEquals("sethome base", EssentialsMenus.setHomeCommand("  BaSe "));
        assertEquals("sethome my-home_2", EssentialsMenus.setHomeCommand("My-Home_2"));
    }

    @Test
    void defaultMeansTheBareCommand() {
        assertEquals("sethome", EssentialsMenus.setHomeCommand("default"));
        assertEquals("sethome", EssentialsMenus.setHomeCommand(" DEFAULT "));
    }

    @Test
    void blankOverlongAndIllegalAnswersAreRefused() {
        assertNull(EssentialsMenus.setHomeCommand(""));
        assertNull(EssentialsMenus.setHomeCommand("   "));
        assertNull(EssentialsMenus.setHomeCommand("0123456789abcdefg")); // 17 chars
        assertNull(EssentialsMenus.setHomeCommand("dot.name"));
        assertNull(EssentialsMenus.setHomeCommand(null)); // cancelled/expired
    }
}
