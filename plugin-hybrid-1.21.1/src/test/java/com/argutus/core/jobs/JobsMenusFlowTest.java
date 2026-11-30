package com.argutus.core.jobs;

import com.argutus.core.module.ConfirmArm;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.7.9 GUI-flow fix pass (audit S2): closing the jobs panel
 * warns only when there is an un-applied edit to lose. The warning
 * test is this pure comparison between the holder's draft picks and
 * the live set - after a successful Confirm or lock-in the two
 * agree, so those closes never warn.
 *
 * The 1.7.10 tail fix (re-audit NEW-1): the armed lock-in button
 * promises "do anything else to back out", so the click handler
 * disarms on every action but the lock-in button itself - pinned
 * here as the pure {@link JobsMenus#disarmsLockIn} test plus the
 * composed arm sequence a status-view detour now produces.
 *
 * The 1.7.11 micro-fix (targeted verification residual): the
 * max-jobs refusal branch in togglePick disarmed and returned
 * without re-rendering, so the panel kept showing the armed
 * lock-in button over a dropped arm for one click. togglePick is
 * Bukkit-coupled (live Player/module), so that branch is pinned
 * by source wiring below rather than by a behavioural test.
 */
class JobsMenusFlowTest {

    @Test
    void identicalSetsDoNotWarn() {
        Set<Job> picks = EnumSet.of(Job.MINER, Job.FARMER);
        Set<Job> live = EnumSet.of(Job.FARMER, Job.MINER);
        assertFalse(JobsMenus.picksDiffer(picks, live));
    }

    @Test
    void anAddedPickWarns() {
        assertTrue(JobsMenus.picksDiffer(
                EnumSet.of(Job.MINER, Job.FARMER), EnumSet.of(Job.MINER)));
    }

    @Test
    void aRemovedPickWarns() {
        assertTrue(JobsMenus.picksDiffer(
                EnumSet.of(Job.MINER), EnumSet.of(Job.MINER, Job.FARMER)));
    }

    @Test
    void emptyAgainstEmptyDoesNotWarn() {
        assertFalse(JobsMenus.picksDiffer(
                EnumSet.noneOf(Job.class), EnumSet.noneOf(Job.class)));
    }

    @Test
    void aFirstEverPickWarns() {
        assertTrue(JobsMenus.picksDiffer(
                EnumSet.of(Job.FISHER), EnumSet.noneOf(Job.class)));
    }

    @Test
    void theLockInButtonItselfNeverDisarms() {
        assertFalse(JobsMenus.disarmsLockIn("lockin"),
                "clicking lock-in again must execute, not back out");
    }

    @Test
    void everyOtherPanelActionDisarms() {
        // Every button the panel renders besides lock-in: the view
        // switches, Confirm, Close, the hub route and a pick toggle.
        for (String action : new String[]{"status", "picks", "confirm",
                "close", "corehub", "job:miner"}) {
            assertTrue(JobsMenus.disarmsLockIn(action),
                    action + " must drop the lock-in arm");
        }
    }

    @Test
    void aStatusViewDetourDropsTheArm() {
        // The re-audit's scenario end to end: arm lock-in, detour
        // to the status view and back, then click lock-in - that
        // click must only re-arm, never execute a stale arm.
        ConfirmArm arm = new ConfirmArm();
        assertFalse(arm.click(), "first lock-in click only arms");
        if (JobsMenus.disarmsLockIn("status")) arm.disarm();
        if (JobsMenus.disarmsLockIn("picks")) arm.disarm();
        assertFalse(arm.armed(), "the detour dropped the arm");
        assertFalse(arm.click(), "the next lock-in click only re-arms");
        assertTrue(arm.click(), "and the one after executes");
    }

    @Test
    void theMaxJobsRefusalRerendersBeforeReturning() throws IOException {
        // Source-wiring pin for the 1.7.11 residual: inside
        // togglePick, the max-jobs refusal branch (the "remove one
        // first" message) must re-render the panel it just disarmed
        // before it returns, or rendered state and arm state
        // disagree for exactly one click.
        String src = Files.readString(Path.of(
                "src/main/java/com/argutus/core/jobs/JobsMenus.java"));
        int method = src.indexOf("private void togglePick");
        assertTrue(method >= 0, "togglePick must exist");
        int refusal = src.indexOf("remove one first", method);
        assertTrue(refusal > method, "the refusal branch must exist");
        int branchEnd = src.indexOf("} else {", refusal);
        assertTrue(branchEnd > refusal, "the refusal branch must end");
        String branch = src.substring(refusal, branchEnd);
        int render = branch.indexOf("render(player, holder);");
        int ret = branch.indexOf("return;");
        assertTrue(render >= 0, "the refusal branch must re-render");
        assertTrue(ret > render, "the re-render must precede the return");
    }
}
