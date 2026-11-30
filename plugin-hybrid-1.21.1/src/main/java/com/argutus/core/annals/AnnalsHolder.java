package com.argutus.core.annals;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Inventory holder carrying annals GUI state (house pattern):
 * which view is showing and the entry-picker page.
 */
public final class AnnalsHolder implements InventoryHolder {

    public enum View {
        /** The latest entries - the read pair's GUI leg. */
        LATEST,
        /** The correct flow's entry picker (admin). */
        ENTRIES
    }

    public View view = View.LATEST;
    public int page;

    private Inventory inventory;

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
