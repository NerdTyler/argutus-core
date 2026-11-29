package com.argutus.core.market;

/**
 * Bounded-retry gate for market discovery (audit MED-13).
 *
 * Discovery re-runs only while the cached state is incomplete and at
 * least the minimum interval has passed since the last attempt, so a
 * DivinityEconomy whose data becomes ready after Core enables is
 * picked up on a later /market open - without re-reading its data
 * files on every render, and never again once the state is complete.
 */
public final class Rediscovery {

    private Rediscovery() {
    }

    /**
     * True when a fresh discovery attempt is due: the state is
     * incomplete AND (no attempt has been recorded yet OR the minimum
     * interval since the last attempt has elapsed).
     */
    public static boolean due(boolean complete, long lastAttemptMillis,
                              long nowMillis, long minIntervalMillis) {
        if (complete) return false;
        if (lastAttemptMillis <= 0) return true;
        return nowMillis - lastAttemptMillis >= Math.max(0, minIntervalMillis);
    }
}
