package com.argutus.core.market;

import com.argutus.core.module.ConfirmArm;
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

    /**
     * The whole-inventory two-click arms (GUI-flow fix, 1.7.9):
     * "Sell EVERYTHING" and a shift-click sell-all of one line are
     * irreversible whole-stock actions, so the first click only arms
     * and the second executes. lineArmMaterial is the line the line
     * arm is set for; any other action disarms both.
     */
    public final ConfirmArm sellAllArm = new ConfirmArm();
    public final ConfirmArm lineArm = new ConfirmArm();
    public String lineArmMaterial;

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
