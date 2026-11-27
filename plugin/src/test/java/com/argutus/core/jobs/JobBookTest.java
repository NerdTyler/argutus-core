package com.argutus.core.jobs;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobBookTest {

    private static final List<Double> MULTIPLIERS = List.of(1.0, 0.7, 0.45);
    private static final double CAP = 1000.0;
    private static final long COOLDOWN = 86_400_000L; // 24h
    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 25);
    private static final LocalDate DAY2 = LocalDate.of(2026, 11, 26);

    // ------------------------------------------------------------ multiplier

    @Test
    void multiplierFollowsJoinedCount() {
        assertEquals(0.0, JobBook.multiplier(0, MULTIPLIERS));
        assertEquals(1.0, JobBook.multiplier(1, MULTIPLIERS));
        assertEquals(0.7, JobBook.multiplier(2, MULTIPLIERS));
        assertEquals(0.45, JobBook.multiplier(3, MULTIPLIERS));
    }

    @Test
    void multiplierClampsBeyondListAndHonorsCustomValues() {
        assertEquals(0.45, JobBook.multiplier(9, MULTIPLIERS));
        assertEquals(0.5, JobBook.multiplier(2, List.of(1.0, 0.5)));
        assertEquals(0.0, JobBook.multiplier(1, List.of()));
    }

    @Test
    void secondJobReducesPerActionPay() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        assertEquals(10.0, book.earn(player, Job.MINER, 10.0, DAY1, CAP, MULTIPLIERS).money());
        book.join(player, Job.FISHER, 0L, 3, 0L);
        assertEquals(7.0, book.earn(player, Job.MINER, 10.0, DAY1, CAP, MULTIPLIERS).money(), 1e-9);
    }

    // --------------------------------------------------------- cap + overflow

    @Test
    void underCapPaysAllMoney() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        JobBook.EarnOutcome outcome = book.earn(player, Job.MINER, 5.0, DAY1, CAP, MULTIPLIERS);
        assertEquals(5.0, outcome.money());
        assertEquals(0.0, outcome.xp());
        assertEquals(5.0, book.data(player).earnedToday());
        assertEquals(5.0, book.data(player).pending());
    }

    @Test
    void earnCrossingTheCapSplitsMoneyAndXp() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        book.earn(player, Job.MINER, 600.0, DAY1, CAP, MULTIPLIERS);
        JobBook.EarnOutcome outcome = book.earn(player, Job.MINER, 600.0, DAY1, CAP, MULTIPLIERS);
        assertEquals(400.0, outcome.money());
        assertEquals(200.0, outcome.xp());
        assertEquals(1000.0, book.data(player).earnedToday());
        assertEquals(200.0, book.data(player).bankedXp().get("mining"));
    }

    @Test
    void atCapEverythingBanksAsXp() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        book.earn(player, Job.MINER, 1000.0, DAY1, CAP, MULTIPLIERS);
        JobBook.EarnOutcome outcome = book.earn(player, Job.MINER, 25.0, DAY1, CAP, MULTIPLIERS);
        assertEquals(0.0, outcome.money());
        assertEquals(25.0, outcome.xp());
        // Pending pay is untouched by overflow actions.
        assertEquals(1000.0, book.data(player).pending());
        assertEquals(25.0, book.data(player).bankedXp().get("mining"));
    }

    @Test
    void unjoinedJobEarnsNothing() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        JobBook.EarnOutcome outcome = book.earn(player, Job.HUNTER, 0.75, DAY1, CAP, MULTIPLIERS);
        assertEquals(0.0, outcome.money());
        assertEquals(0.0, outcome.xp());
        assertEquals(0L, book.data(player).lifetimeActions().getOrDefault(Job.HUNTER, 0L));
    }

    @Test
    void overflowGoesToTheJobsOwnSkillBucket() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.FISHER, 0L, 3, 0L);
        book.earn(player, Job.FISHER, 1000.0, DAY1, CAP, MULTIPLIERS);
        book.earn(player, Job.FISHER, 3.0, DAY1, CAP, MULTIPLIERS);
        assertEquals(3.0, book.data(player).bankedXp().get("fishing"));
        assertTrue(book.data(player).bankedXp().getOrDefault("mining", 0.0) == 0.0);
    }

    @Test
    void lifetimeCountersTrackActionsAndMoneyOnly() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        book.earn(player, Job.MINER, 600.0, DAY1, CAP, MULTIPLIERS);
        book.earn(player, Job.MINER, 600.0, DAY1, CAP, MULTIPLIERS); // 400 money + 200 xp
        assertEquals(2L, book.data(player).lifetimeActions().get(Job.MINER));
        assertEquals(1000.0, book.data(player).lifetimeEarnings().get(Job.MINER));
    }

    // -------------------------------------------------------------- rollover

    @Test
    void dayRolloverResetsEarningsButKeepsBankAndPending() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        book.earn(player, Job.MINER, 1200.0, DAY1, CAP, MULTIPLIERS); // 1000 money + 200 xp
        JobBook.EarnOutcome day2 = book.earn(player, Job.MINER, 10.0, DAY2, CAP, MULTIPLIERS);
        assertEquals(10.0, day2.money());
        assertEquals(10.0, book.data(player).earnedToday());
        assertEquals(200.0, book.data(player).bankedXp().get("mining"));
        assertEquals(1010.0, book.data(player).pending());
    }

    // -------------------------------------------------------------- cooldown

    @Test
    void firstJoinIsFreeThenChangesAreOnCooldown() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        assertEquals(JobBook.ChangeResult.OK, book.join(player, Job.MINER, 1_000L, 3, COOLDOWN));
        assertEquals(JobBook.ChangeResult.ON_COOLDOWN, book.join(player, Job.FISHER, 2_000L, 3, COOLDOWN));
        assertEquals(JobBook.ChangeResult.ON_COOLDOWN, book.leave(player, Job.MINER, 2_000L, COOLDOWN));
    }

    @Test
    void changeAllowedAgainExactlyAtCooldownExpiry() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 1_000L, 3, COOLDOWN);
        long atExpiry = 1_000L + COOLDOWN;
        assertEquals(0, JobBook.cooldownRemainingMillis(book.data(player), atExpiry, COOLDOWN));
        assertEquals(JobBook.ChangeResult.OK, book.leave(player, Job.MINER, atExpiry, COOLDOWN));
        // Leaving restarts the clock.
        assertEquals(JobBook.ChangeResult.ON_COOLDOWN, book.join(player, Job.DIGGER, atExpiry + 1, 3, COOLDOWN));
    }

    @Test
    void membershipResultsTakePriority() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        assertEquals(JobBook.ChangeResult.ALREADY_MEMBER, book.join(player, Job.MINER, 1L, 3, 0L));
        assertEquals(JobBook.ChangeResult.NOT_MEMBER, book.leave(player, Job.HUNTER, 1L, 0L));
    }

    @Test
    void maxJobsEnforced() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        book.join(player, Job.DIGGER, 0L, 3, 0L);
        book.join(player, Job.FARMER, 0L, 3, 0L);
        assertEquals(JobBook.ChangeResult.MAX_JOBS, book.join(player, Job.HUNTER, 0L, 3, 0L));
    }

    // --------------------------------------------------------------- pending

    @Test
    void drainAndRestorePending() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, 0L, 3, 0L);
        book.earn(player, Job.MINER, 42.5, DAY1, CAP, MULTIPLIERS);
        assertEquals(42.5, book.drainPending(player));
        assertEquals(0.0, book.data(player).pending());
        assertEquals(0.0, book.drainPending(player));
        book.restorePending(player, 42.5);
        assertEquals(42.5, book.data(player).pending());
    }
}
