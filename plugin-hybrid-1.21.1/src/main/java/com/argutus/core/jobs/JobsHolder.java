package com.argutus.core.jobs;

import com.argutus.core.module.ConfirmArm;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.EnumSet;
import java.util.Set;

/**
 * Inventory holder carrying jobs GUI state (house pattern, as in the
 * market's MarketHolder): the picks being edited, and which of the two
 * views is showing. Picks live here, not in the JobBook, until Confirm
 * applies them - since 1.7.5 through the same per-change operations
 * the text commands use (one join, leave or swap per day after the
 * initial selection), never as a whole-set replacement.
 */
public final class JobsHolder implements InventoryHolder {

    /** The job set currently picked in the panel (starts as the live set). */
    public final Set<Job> picks = EnumSet.noneOf(Job.class);

    /** True while the read-only status & stats view is showing. */
    public boolean showStatus;

    /**
     * The lock-in two-click arm (GUI-flow fix, 1.7.9): lock-in ends
     * the free initial selection for good, so the first click only
     * arms the button and the second executes. Toggling any pick
     * disarms - the set being locked in must be the set that was
     * shown armed.
     */
    public final ConfirmArm lockInArm = new ConfirmArm();

    private Inventory inventory;

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
