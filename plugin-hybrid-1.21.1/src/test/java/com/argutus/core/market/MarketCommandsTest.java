package com.argutus.core.market;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.7.7 pre-deploy fix (PD-CORE-2): /market registers a tab
 * completer like every other command in the plugin (it was the last
 * executor-only command). It takes no arguments, so the completer's
 * contract is "always empty" - the /guide and /essentials pattern
 * (GuideCommandsTest, EssentialsOpenerTest).
 */
class MarketCommandsTest {

    @Test
    void tabCompleteIsRegisteredAndAlwaysEmpty() {
        // The completer never touches the menus, so null menus
        // suffice to pin the contract.
        MarketCommands commands = new MarketCommands(null);
        assertTrue(commands.onTabComplete(null, null, "market", new String[]{""}).isEmpty());
        assertTrue(commands.onTabComplete(null, null, "market", new String[]{"x"}).isEmpty());
    }
}
