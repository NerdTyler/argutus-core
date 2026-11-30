package com.argutus.core.module;

/**
 * A two-click confirmation arm for irreversible GUI actions (GUI-flow
 * fix pass, 1.7.9): the first click on the action arms it and the
 * panel re-renders in its armed state; the second click executes.
 * Any other flow action disarms. Pure state, no Bukkit types, so the
 * arm's contract is pinnable without a server.
 *
 * One arm guards one action. Where the target matters (a named home,
 * a market line), the holder keeps the armed target beside the arm
 * and re-arms from scratch when the target changes.
 */
public final class ConfirmArm {

    private boolean armed;

    /**
     * Registers a click on the guarded action. Returns true when
     * this click should EXECUTE the action (the arm was set and is
     * now consumed); false when this click only armed it.
     */
    public boolean click() {
        if (armed) {
            armed = false;
            return true;
        }
        armed = true;
        return false;
    }

    public boolean armed() {
        return armed;
    }

    /** Drops the arm without executing (another action intervened). */
    public void disarm() {
        armed = false;
    }
}
