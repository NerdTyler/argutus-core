package com.argutus.core.guide;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.7.5 parity fix: /guide registers a tab completer like every
 * other command in the plugin. It takes no arguments, so the
 * completer's contract is simply "always empty".
 */
class GuideCommandsTest {

    @Test
    void tabCompleteIsRegisteredAndAlwaysEmpty() {
        // The completer never touches the module, so a null module
        // suffices to pin the contract.
        GuideCommands commands = new GuideCommands(null);
        assertTrue(commands.onTabComplete(null, null, "guide", new String[]{""}).isEmpty());
        assertTrue(commands.onTabComplete(null, null, "guide", new String[]{"x"}).isEmpty());
    }
}
