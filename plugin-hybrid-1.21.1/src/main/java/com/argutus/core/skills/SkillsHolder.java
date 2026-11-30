package com.argutus.core.skills;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Inventory holder carrying skills GUI state (house pattern): the
 * overview, or one skill's detail view.
 */
public final class SkillsHolder implements InventoryHolder {

    /** The skill open in the detail view; null = the overview. */
    public Skill selected;

    private Inventory inventory;

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
