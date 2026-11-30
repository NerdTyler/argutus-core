package com.argutus.core.blueprint;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Inventory holder carrying blueprint GUI state (house pattern): which
 * view is showing, the library page, and the flow context - the
 * design open in the detail view, and for the approval flows the
 * faction (and category type) being acted on.
 */
public final class BlueprintHolder implements InventoryHolder {

    public enum View {
        HUB, LIBRARY, DETAIL, SHARING, SCOPE, CATEGORY, REVOKE_LIST, REVOKE_CONFIRM, IMPORT_FILES
    }

    public View view = View.HUB;

    /** Library page (also used by the revoke list and import files). */
    public int page;

    /** LIBRARY click mode: "browse" opens the detail view, "approve" the scope picker. */
    public String mode = "browse";

    /** The design open in DETAIL / SHARING / SCOPE. */
    public String blueprintId;

    /** The faction key the approval flows act on. */
    public String faction;

    /** The building type the category flow acts on. */
    public String categoryType;

    /** The approval the REVOKE_CONFIRM screen is confirming (1.7.9). */
    public String revokeId;

    private Inventory inventory;

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
