package com.argutus.core.jobs;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.EnumSet;
import java.util.Set;

/**
 * Inventory holder carrying jobs GUI state (house pattern, as in the
 * market's MarketHolder): the picks being edited. Picks live here, not
 * in the JobBook, until Confirm applies them in one JobBook.selectJobs
 * call - that is what makes the initial selection a single all-at-once
 * act in the GUI, and a post-initial edit a single daily change.
 */
public final class JobsHolder implements InventoryHolder {

    /** The job set currently picked in the panel (starts as the live set). */
    public final Set<Job> picks = EnumSet.noneOf(Job.class);
    private Inventory inventory;

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
