package com.argutus.core.jobs;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Audit A-1 support (v1.7.1): the cross-plugin counter API on
 * JobsModule. Two earn calls through the API - one per overload -
 * share the ONE Jobs daily counter and cap together at the locked
 * 1,000/day, with the overflow banking as XP in the job's skill
 * bucket. The module is constructed un-enabled (config defaults:
 * cap 1,000, multipliers 1.0/0.7/0.45), and the Player is a bare
 * proxy - the earn path only ever asks it for its UUID.
 */
class CrossPluginCounterApiTest {

    private Player fakePlayer(UUID id) {
        return (Player) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "toString" -> "FakePlayer[" + id + "]";
                    case "hashCode" -> id.hashCode();
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void twoApiCallsShareOneCounterAndCapTogether() {
        JobsModule module = new JobsModule(null);
        UUID id = UUID.randomUUID();
        Player player = fakePlayer(id);
        module.book().join(id, Job.FARMER, java.time.LocalDate.of(2026, 11, 25), 3);

        // First call (enum form): 600 of the 1,000 cap pays in full.
        assertEquals(600.0, module.earnThroughDailyCounter(player, Job.FARMER, 600.0, "EXCHANGE"));
        // Second call (string-id form, the reflective Companies route):
        // only 400 of room remains - the counter is shared, not per-API.
        assertEquals(400.0, module.earnThroughDailyCounter(player, "farmer", 600.0, "EXCHANGE"));

        assertEquals(1000.0, module.book().data(id).earnedToday());
        assertEquals(1000.0, module.book().data(id).pending());
        // The 200 past the cap banked as overflow XP in the farming bucket.
        assertEquals(200.0, module.book().data(id).bankedXp().get("farming"));
        // And a third call pays no money at all - the cap is spent.
        assertEquals(0.0, module.earnThroughDailyCounter(player, Job.FARMER, 50.0, "EXCHANGE"));
    }

    @Test
    void apiHonoursMembershipAndRejectsBadInput() {
        JobsModule module = new JobsModule(null);
        UUID id = UUID.randomUUID();
        Player player = fakePlayer(id);
        module.book().join(id, Job.FARMER, java.time.LocalDate.of(2026, 11, 25), 3);

        // Not a Miner: the membership gate is the jobs book's, unchanged.
        assertEquals(0.0, module.earnThroughDailyCounter(player, Job.MINER, 100.0, "EXCHANGE"));
        // Unknown job id, non-positive amounts and nulls pay nothing.
        assertEquals(0.0, module.earnThroughDailyCounter(player, "exchange", 100.0, "EXCHANGE"));
        assertEquals(0.0, module.earnThroughDailyCounter(player, Job.FARMER, 0.0, "EXCHANGE"));
        assertEquals(0.0, module.earnThroughDailyCounter(player, Job.FARMER, -5.0, "EXCHANGE"));
        assertEquals(0.0, module.earnThroughDailyCounter(null, Job.FARMER, 100.0, "EXCHANGE"));
        assertEquals(0.0, module.book().data(id).earnedToday());
    }
}
