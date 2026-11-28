package com.argutus.core.livestock;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Inventory holder carrying livestock GUI state (house pattern, as in
 * the market's MarketHolder): which view is showing. The click handler
 * keys off this holder type, so no other inventory can be mistaken
 * for the livestock panel.
 */
public final class LivestockHolder implements InventoryHolder {

    public enum View {
        HERD,
        RATES,
        RULES
    }

    public View view;
    private Inventory inventory;

    public LivestockHolder(View view) {
        this.view = view;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
