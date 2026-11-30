package com.argutus.core;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Inventory holder for the /core menu hub (house pattern). The hub
 * has a single view - the module list - so the holder carries only
 * the inventory itself.
 */
public final class CoreHolder implements InventoryHolder {

    private Inventory inventory;

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
