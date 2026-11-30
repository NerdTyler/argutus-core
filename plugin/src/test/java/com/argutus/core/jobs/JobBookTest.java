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
        book.join(player, Job.MINER, DAY1, 3);
        assertEquals(10.0, book.earn(player, Job.MINER, 10.0, DAY1, CAP, MULTIPLIERS).money());
        book.join(player, Job.FISHER, DAY1, 3);
        assertEquals(7.0, book.earn(player, Job.MINER, 10.0, DAY1, CAP, MULTIPLIERS).money(), 1e-9);
    }

    // --------------------------------------------------------- cap + overflow

    @Test
    void underCapPaysAllMoney() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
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
        book.join(player, Job.MINER, DAY1, 3);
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
        book.join(player, Job.MINER, DAY1, 3);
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
        book.join(player, Job.MINER, DAY1, 3);
        JobBook.EarnOutcome outcome = book.earn(player, Job.HUNTER, 0.75, DAY1, CAP, MULTIPLIERS);
        assertEquals(0.0, outcome.money());
        assertEquals(0.0, outcome.xp());
        assertEquals(0L, book.data(player).lifetimeActions().getOrDefault(Job.HUNTER, 0L));
    }

    @Test
    void overflowGoesToTheJobsOwnSkillBucket() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.FISHER, DAY1, 3);
        book.earn(player, Job.FISHER, 1000.0, DAY1, CAP, MULTIPLIERS);
        book.earn(player, Job.FISHER, 3.0, DAY1, CAP, MULTIPLIERS);
        assertEquals(3.0, book.data(player).bankedXp().get("fishing"));
        assertTrue(book.data(player).bankedXp().getOrDefault("mining", 0.0) == 0.0);
    }

    @Test
    void lifetimeCountersTrackActionsAndMoneyOnly() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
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
        book.join(player, Job.MINER, DAY1, 3);
        book.earn(player, Job.MINER, 1200.0, DAY1, CAP, MULTIPLIERS); // 1000 money + 200 xp
        JobBook.EarnOutcome day2 = book.earn(player, Job.MINER, 10.0, DAY2, CAP, MULTIPLIERS);
        assertEquals(10.0, day2.money());
        assertEquals(10.0, book.data(player).earnedToday());
        assertEquals(200.0, book.data(player).bankedXp().get("mining"));
        assertEquals(1010.0, book.data(player).pending());
    }

    // ------------------------------------------- selection + swap (2026-11-28)

    @Test
    void initialSelectionIsAllAtOnceAndFree() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        // The whole set in one session, no cooldown, no swap consumed.
        assertEquals(JobBook.ChangeResult.OK, book.join(player, Job.MINER, DAY1, 3));
        assertEquals(JobBook.ChangeResult.OK, book.join(player, Job.DIGGER, DAY1, 3));
        assertEquals(JobBook.ChangeResult.OK, book.join(player, Job.FARMER, DAY1, 3));
        assertTrue(JobBook.inInitialSelection(book.data(player)));
        assertTrue(JobBook.swapAvailable(book.data(player), DAY1));
        // Still free to tinker before committing: leave + swap cost nothing.
        assertEquals(JobBook.ChangeResult.OK, book.leave(player, Job.FARMER, DAY1));
        assertEquals(JobBook.ChangeResult.OK, book.swap(player, Job.DIGGER, Job.HUNTER, DAY1));
        assertTrue(JobBook.swapAvailable(book.data(player), DAY1));
    }

    @Test
    void initialSelectionEnforcesMaxJobs() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        book.join(player, Job.DIGGER, DAY1, 3);
        book.join(player, Job.FARMER, DAY1, 3);
        assertEquals(JobBook.ChangeResult.MAX_JOBS, book.join(player, Job.HUNTER, DAY1, 3));
        // The GUI whole-set call enforces the same cap.
        assertEquals(JobBook.ChangeResult.MAX_JOBS, book.selectJobs(player,
                java.util.EnumSet.of(Job.MINER, Job.DIGGER, Job.FARMER, Job.HUNTER), DAY1, 3));
    }

    @Test
    void confirmCommitsAndFirstChangeConsumesTheDay() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        book.join(player, Job.DIGGER, DAY1, 3);
        assertTrue(book.confirmSelection(player));
        assertTrue(JobBook.swapAvailable(book.data(player), DAY1)); // commit itself is free
        assertEquals(JobBook.ChangeResult.OK, book.swap(player, Job.DIGGER, Job.HUNTER, DAY1));
        assertEquals(DAY1, book.data(player).lastSwapDate());
    }

    @Test
    void secondChangeSameDayIsRefused() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        book.confirmSelection(player);
        assertEquals(JobBook.ChangeResult.OK, book.join(player, Job.DIGGER, DAY1, 3)); // the day's change
        assertEquals(JobBook.ChangeResult.SWAP_USED, book.join(player, Job.FARMER, DAY1, 3));
        assertEquals(JobBook.ChangeResult.SWAP_USED, book.leave(player, Job.MINER, DAY1));
        assertEquals(JobBook.ChangeResult.SWAP_USED, book.swap(player, Job.MINER, Job.HUNTER, DAY1));
        assertEquals(JobBook.ChangeResult.SWAP_USED, book.selectJobs(player,
                java.util.EnumSet.of(Job.HUNTER), DAY1, 3));
    }

    @Test
    void changeAllowedAgainAfterMidnight() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        book.confirmSelection(player);
        assertEquals(JobBook.ChangeResult.OK, book.leave(player, Job.MINER, DAY1));
        assertEquals(JobBook.ChangeResult.SWAP_USED, book.join(player, Job.DIGGER, DAY1, 3));
        // The next Detroit day frees the next change.
        assertEquals(JobBook.ChangeResult.OK, book.join(player, Job.DIGGER, DAY2, 3));
        assertEquals(DAY2, book.data(player).lastSwapDate());
    }

    @Test
    void earningCommitsTheSelection() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        assertTrue(JobBook.inInitialSelection(book.data(player)));
        book.earn(player, Job.MINER, 10.0, DAY1, CAP, MULTIPLIERS);
        assertTrue(book.data(player).selectionCommitted());
        // Post-commit changes follow the daily rule from the same day.
        assertEquals(JobBook.ChangeResult.OK, book.join(player, Job.DIGGER, DAY1, 3));
        assertEquals(JobBook.ChangeResult.SWAP_USED, book.leave(player, Job.MINER, DAY1));
    }

    @Test
    void selectJobsCommitsInitialSelectionForFree() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        assertEquals(JobBook.ChangeResult.OK, book.selectJobs(player,
                java.util.EnumSet.of(Job.MINER, Job.FISHER), DAY1, 3));
        assertTrue(book.data(player).selectionCommitted());
        assertTrue(JobBook.swapAvailable(book.data(player), DAY1)); // commit consumed nothing
        assertEquals(JobBook.ChangeResult.OK, book.swap(player, Job.FISHER, Job.HUNTER, DAY1));
    }

    @Test
    void selectJobsWithUnchangedSetIsFreeEvenAfterSwapUsed() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        book.confirmSelection(player);
        assertEquals(JobBook.ChangeResult.OK, book.join(player, Job.DIGGER, DAY1, 3)); // swap used
        assertEquals(JobBook.ChangeResult.OK, book.selectJobs(player,
                java.util.EnumSet.of(Job.MINER, Job.DIGGER), DAY1, 3)); // no change: no second charge
    }

    @Test
    void swapResultPriorities() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        book.join(player, Job.DIGGER, DAY1, 3);
        assertEquals(JobBook.ChangeResult.ALREADY_MEMBER, book.swap(player, Job.MINER, Job.DIGGER, DAY1));
        assertEquals(JobBook.ChangeResult.NOT_MEMBER, book.swap(player, Job.HUNTER, Job.FARMER, DAY1));
    }

    @Test
    void membershipResultsTakePriority() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        assertEquals(JobBook.ChangeResult.ALREADY_MEMBER, book.join(player, Job.MINER, DAY1, 3));
        assertEquals(JobBook.ChangeResult.NOT_MEMBER, book.leave(player, Job.HUNTER, DAY1));
    }

    @Test
    void maxJobsEnforced() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        book.join(player, Job.DIGGER, DAY1, 3);
        book.join(player, Job.FARMER, DAY1, 3);
        assertEquals(JobBook.ChangeResult.MAX_JOBS, book.join(player, Job.HUNTER, DAY1, 3));
    }

    // ------------------------------------------- classifyChange (1.7.5 parity)

    @Test
    void classifyChangeShapes() {
        var none = JobBook.classifyChange(
                java.util.EnumSet.of(Job.MINER, Job.FARMER),
                java.util.EnumSet.of(Job.FARMER, Job.MINER));
        assertEquals(JobBook.ChangeShape.NONE, none.shape());

        var join = JobBook.classifyChange(
                java.util.EnumSet.of(Job.MINER),
                java.util.EnumSet.of(Job.MINER, Job.FARMER));
        assertEquals(JobBook.ChangeShape.JOIN, join.shape());
        assertEquals(Job.FARMER, join.joined());

        var leave = JobBook.classifyChange(
                java.util.EnumSet.of(Job.MINER, Job.FARMER),
                java.util.EnumSet.of(Job.MINER));
        assertEquals(JobBook.ChangeShape.LEAVE, leave.shape());
        assertEquals(Job.FARMER, leave.left());

        var swap = JobBook.classifyChange(
                java.util.EnumSet.of(Job.MINER, Job.FARMER),
                java.util.EnumSet.of(Job.MINER, Job.HUNTER));
        assertEquals(JobBook.ChangeShape.SWAP, swap.shape());
        assertEquals(Job.FARMER, swap.left());
        assertEquals(Job.HUNTER, swap.joined());

        // The pre-1.7.5 GUI shape: a whole new set for one change.
        var multiple = JobBook.classifyChange(
                java.util.EnumSet.of(Job.MINER, Job.FARMER, Job.FISHER),
                java.util.EnumSet.of(Job.WOODCUTTER, Job.DIGGER, Job.HUNTER));
        assertEquals(JobBook.ChangeShape.MULTIPLE, multiple.shape());

        var twoJoins = JobBook.classifyChange(
                java.util.EnumSet.of(Job.MINER),
                java.util.EnumSet.of(Job.MINER, Job.FARMER, Job.FISHER));
        assertEquals(JobBook.ChangeShape.MULTIPLE, twoJoins.shape());
    }

    @Test
    void classifiedSingleChangeAppliesThroughTheTextOperations() {
        // The GUI now applies exactly what classifyChange names, via
        // the same join/leave/swap calls the text commands make: one
        // change consumes the day, a second is refused.
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        book.join(player, Job.FARMER, DAY1, 3);
        book.confirmSelection(player);

        var change = JobBook.classifyChange(book.data(player).jobs(),
                java.util.EnumSet.of(Job.MINER, Job.HUNTER));
        assertEquals(JobBook.ChangeShape.SWAP, change.shape());
        assertEquals(JobBook.ChangeResult.OK,
                book.swap(player, change.left(), change.joined(), DAY1));
        assertEquals(JobBook.ChangeResult.SWAP_USED,
                book.leave(player, Job.MINER, DAY1));
    }

    // --------------------------------------------------------------- pending

    @Test
    void drainAndRestorePending() {
        JobBook book = new JobBook();
        UUID player = UUID.randomUUID();
        book.join(player, Job.MINER, DAY1, 3);
        book.earn(player, Job.MINER, 42.5, DAY1, CAP, MULTIPLIERS);
        assertEquals(42.5, book.drainPending(player));
        assertEquals(0.0, book.data(player).pending());
        assertEquals(0.0, book.drainPending(player));
        book.restorePending(player, 42.5);
        assertEquals(42.5, book.data(player).pending());
    }
}
