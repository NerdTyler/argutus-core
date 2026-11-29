package com.argutus.core.market;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Audit MED-13: market re-discovery is due only while the cached
 * state is incomplete, and at most once per minimum interval.
 */
class RediscoveryTest {

    private static final long INTERVAL = 5_000L;

    @Test
    void completeStateIsNeverDue() {
        assertFalse(Rediscovery.due(true, 0, 1_000_000, INTERVAL));
        assertFalse(Rediscovery.due(true, 100, 1_000_000, INTERVAL));
    }

    @Test
    void incompleteWithNoAttemptYetIsDue() {
        assertTrue(Rediscovery.due(false, 0, 1_000, INTERVAL));
    }

    @Test
    void incompleteWithinIntervalIsNotDue() {
        assertFalse(Rediscovery.due(false, 10_000, 10_000 + INTERVAL - 1, INTERVAL));
    }

    @Test
    void incompleteAfterIntervalIsDue() {
        assertTrue(Rediscovery.due(false, 10_000, 10_000 + INTERVAL, INTERVAL));
        assertTrue(Rediscovery.due(false, 10_000, 10_000 + INTERVAL + 1, INTERVAL));
    }
}
