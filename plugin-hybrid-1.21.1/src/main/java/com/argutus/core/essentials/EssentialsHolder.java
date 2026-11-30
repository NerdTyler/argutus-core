package com.argutus.core.essentials;

import com.argutus.core.module.ConfirmArm;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Inventory holder carrying essentials GUI state (house pattern):
 * which view is showing, the list page, and whether the homes view is
 * in delete mode (clicks delete instead of teleporting).
 */
public final class EssentialsHolder implements InventoryHolder {

    public enum View {
        HUB, HOMES, WARPS, TPA_PLAYERS, MSG_PLAYERS
    }

    public View view = View.HUB;
    public int page;
    public boolean deleteMode;

    /**
     * The delete two-click arm (GUI-flow fix, 1.7.9): in delete mode
     * the first click on a home/warp only arms that entry and the
     * second click on the SAME entry deletes it. deleteArmedFor is
     * the armed action id ("delhome:<name>" / "delwarp:<name>");
     * any other action disarms.
     */
    public final ConfirmArm deleteArm = new ConfirmArm();
    public String deleteArmedFor;

    private Inventory inventory;

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
