package com.argutus.core.module;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.7.9 GUI-flow fix pass: irreversible GUI actions (Jobs
 * lock-in, Essentials delete mode, Market sell-everything and
 * shift-click sell-all) sit behind the shared two-click arm. These
 * pin the arm's contract: the first click only arms, the second
 * executes and consumes, and a disarm resets to the first click.
 */
class ConfirmArmTest {

    @Test
    void firstClickArmsSecondClickExecutes() {
        ConfirmArm arm = new ConfirmArm();
        assertFalse(arm.armed());
        assertFalse(arm.click(), "first click must not execute");
        assertTrue(arm.armed());
        assertTrue(arm.click(), "second click executes");
        assertFalse(arm.armed(), "executing consumes the arm");
    }

    @Test
    void disarmResetsToFirstClick() {
        ConfirmArm arm = new ConfirmArm();
        assertFalse(arm.click());
        arm.disarm();
        assertFalse(arm.armed());
        assertFalse(arm.click(), "after a disarm the next click only arms again");
        assertTrue(arm.click());
    }

    @Test
    void armsAreIndependent() {
        ConfirmArm a = new ConfirmArm();
        ConfirmArm b = new ConfirmArm();
        assertFalse(a.click());
        assertFalse(b.armed(), "arming one action never arms another");
        assertFalse(b.click());
        assertTrue(a.click(), "the first arm still executes on its own second click");
    }
}
