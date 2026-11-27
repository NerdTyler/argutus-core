package com.argutus.core.market;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Inventory holder carrying market GUI state (house pattern, as in
 * ArgutusCompanies' Holder): which view is showing and on which page.
 * The click handler keys off this holder type, so no other inventory
 * can be mistaken for the market.
 */
public final class MarketHolder implements InventoryHolder {

    public enum View {
        SELL,
        BUY
    }

    public View view;
    public int page;
    private Inventory inventory;

    public MarketHolder(View view) {
        this.view = view;
        this.page = 0;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
