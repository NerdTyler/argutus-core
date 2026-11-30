package com.argutus.core.essentials;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.7.6 parity mop-up (re-audit NEW-1): /essentials registers a
 * tab completer like every other command in the plugin (it was the
 * fix build's own new command, registered executor-only). It takes
 * no arguments, so the completer's contract is "always empty" -
 * the /guide pattern (GuideCommandsTest).
 */
class EssentialsOpenerTest {

    @Test
    void tabCompleteIsRegisteredAndAlwaysEmpty() {
        // The completer never touches the menus, so null menus
        // suffice to pin the contract.
        EssentialsOpener opener = new EssentialsOpener(null);
        assertTrue(opener.onTabComplete(null, null, "essentials", new String[]{""}).isEmpty());
        assertTrue(opener.onTabComplete(null, null, "essentials", new String[]{"x"}).isEmpty());
    }
}
