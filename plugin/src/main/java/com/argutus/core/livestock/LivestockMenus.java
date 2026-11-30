package com.argutus.core.livestock;

import com.argutus.core.module.Format;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The livestock chest GUI (Phase 5 spec): three views over the same
 * data the /livestock text commands print - Herd (your provenance
 * animals among loaded entities), Rates (the activity pay tables) and
 * Rules (the provenance law in short form, from LivestockText, the
 * one text both surfaces render). The panel is a read model: the
 * paying actions themselves are in-world animal handling, exactly as
 * crop harvesting is in-world and /jobs is its status surface.
 *
 * All clicks and drags in the GUI are cancelled; buttons are tagged
 * with an action id in their persistent data (house pattern).
 */
public final class LivestockMenus implements Listener {

    private static final int SIZE = 54;
    private static final int SLOT_HERD = 45;
    private static final int SLOT_RATES = 46;
    private static final int SLOT_RULES = 47;
    private static final int SLOT_INFO = 49;
    private static final int SLOT_COREHUB = 52;
    private static final int SLOT_CLOSE = 53;

    /**
     * How many herd species the grid cannot show (GUI-flow S10):
     * the Herd grid holds one row per species up to SLOT_HERD, and
     * anything past it is counted on the info tile instead of being
     * silently truncated. Pure - pinnable without a server.
     */
    static int hiddenSpecies(int totalSpecies, int shownSpecies) {
        return Math.max(0, totalSpecies - shownSpecies);
    }

    private final LivestockModule module;
    private final NamespacedKey actionKey;

    public LivestockMenus(LivestockModule module) {
        this.module = module;
        this.actionKey = new NamespacedKey(module.plugin(), "livestock_action");
    }

    // ------------------------------------------------------------ opening

    /** Opens the panel on the Herd view. */
    public void open(Player player) {
        LivestockHolder holder = new LivestockHolder(LivestockHolder.View.HERD);
        Inventory inventory = Bukkit.createInventory(holder, SIZE,
                Component.text("Livestock - Your Herd"));
        holder.setInventory(inventory);
        render(player, holder);
        player.openInventory(inventory);
    }

    private void render(Player player, LivestockHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        switch (holder.view) {
            case HERD -> renderHerd(player, inventory);
            case RATES -> renderRates(inventory);
            case RULES -> renderRules(inventory);
        }
        inventory.setItem(SLOT_HERD, navButton(Material.HAY_BLOCK, "herd", "Your Herd",
                holder.view == LivestockHolder.View.HERD));
        inventory.setItem(SLOT_RATES, navButton(Material.PAPER, "rates", "Pay Rates",
                holder.view == LivestockHolder.View.RATES));
        inventory.setItem(SLOT_RULES, navButton(Material.BOOK, "rules", "Provenance Rules",
                holder.view == LivestockHolder.View.RULES));
        // The route back to the /core hub (GUI-flow S9).
        inventory.setItem(SLOT_COREHUB, button(Material.COMPASS, "corehub",
                "ArgutusCore hub", List.of("Back to the /core menu hub.")));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    // ---------------------------------------------------------------- views

    private void renderHerd(Player player, Inventory inventory) {
        HerdBook herd = module.herdOf(player.getUniqueId());
        int shownSpecies = 0;
        if (herd.isEmpty()) {
            inventory.setItem(13, item(Material.WHEAT, "No provenance animals in loaded land",
                    List.of("Breed two animals with their feed and their calf",
                            "is tagged as yours - it and its line will pay.",
                            "Wild, spawner, spawn-egg and shop animals never pay.")));
        } else {
            int slot = 0;
            for (Map.Entry<String, HerdBook.SpeciesCount> entry : herd.species().entrySet()) {
                if (slot >= SLOT_HERD) break;
                HerdBook.SpeciesCount count = entry.getValue();
                inventory.setItem(slot++, item(speciesIcon(entry.getKey()),
                        HerdBook.display(entry.getKey()) + " x" + count.total(),
                        List.of("Adults: " + count.adults(), "Young: " + count.young())));
            }
            shownSpecies = slot;
        }
        // FA-CORE-1 (1.7.8): the Herd view carries the same
        // viewer-conditioned farmer datum the text status prints -
        // the shared LivestockText line, judged by the one
        // LivestockModule.isFarmer computation.
        List<String> infoLore = new ArrayList<>(List.of(
                "Counts cover loaded animals only - unloaded",
                "stock keeps its tags and counts when its",
                "chunk loads again."));
        // The grid's truncation is pointed at, never silent (S10).
        int hidden = hiddenSpecies(herd.totalSpecies(), shownSpecies);
        if (hidden > 0) {
            infoLore.add("+" + hidden + " more species than the grid can show - "
                    + "/livestock status prints the full herd.");
        }
        if (!module.isFarmer(player.getUniqueId())) {
            infoLore.add(LivestockText.NOT_FARMER_LINE);
        }
        inventory.setItem(SLOT_INFO, item(Material.NAME_TAG,
                herd.totalAnimals() + " animal(s), " + herd.totalSpecies() + " species",
                infoLore));
    }

    private void renderRates(Inventory inventory) {
        int slot = 0;
        for (LivestockRates.Activity activity : LivestockRates.Activity.values()) {
            List<String> lore = new ArrayList<>();
            Map<String, Double> money = module.moneyRates().table(activity);
            if (money.isEmpty()) {
                lore.add("Pays nothing (no rates configured)");
            } else {
                for (Map.Entry<String, Double> entry : money.entrySet()) {
                    String label = entry.getKey().equals(LivestockRates.DEFAULT_KEY)
                            ? "Any other animal" : HerdBook.display(entry.getKey());
                    double xp = module.xpRates().rate(activity, entry.getKey());
                    lore.add(label + " - " + module.formatMoney(entry.getValue())
                            + (xp > 0 ? " · " + Format.trimNumber(xp) + " Farming XP" : ""));
                }
            }
            lore.add("Money needs the Farmer job; the daily cap applies.");
            inventory.setItem(slot++, item(activityIcon(activity), activity.displayName(), lore));
        }
        inventory.setItem(SLOT_INFO, item(Material.NAME_TAG, "Farmer job rates",
                List.of("Overflow past the daily cap becomes",
                        "Farming XP, exactly like crops.")));
    }

    private void renderRules(Inventory inventory) {
        inventory.setItem(13, item(Material.WRITTEN_BOOK, "The provenance law",
                LivestockText.RULES_LINES));
        inventory.setItem(SLOT_INFO, item(Material.NAME_TAG, "One law, both surfaces",
                List.of("/livestock rules prints this same text.")));
    }

    // --------------------------------------------------------------- clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof LivestockHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String action = clicked.getItemMeta().getPersistentDataContainer()
                .get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        switch (action) {
            case "close" -> player.closeInventory();
            case "corehub" -> {
                player.closeInventory();
                if (!player.performCommand("core menu")) {
                    player.sendMessage(Component.text(
                            "That action is unavailable right now.", NamedTextColor.RED));
                }
            }
            case "herd" -> {
                holder.view = LivestockHolder.View.HERD;
                render(player, holder);
            }
            case "rates" -> {
                holder.view = LivestockHolder.View.RATES;
                render(player, holder);
            }
            case "rules" -> {
                holder.view = LivestockHolder.View.RULES;
                render(player, holder);
            }
            default -> {
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof LivestockHolder) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- items

    private ItemStack navButton(Material material, String action, String name, boolean current) {
        return button(material, action, name,
                current ? List.of("You are here") : List.of("Open this view"));
    }

    private ItemStack button(Material material, String action, String name, List<String> lore) {
        ItemStack item = item(material, name, lore);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.GOLD));
        List<Component> loreComponents = new ArrayList<>();
        for (String line : lore) {
            loreComponents.add(Component.text(line, NamedTextColor.GRAY));
        }
        meta.lore(loreComponents);
        item.setItemMeta(meta);
        return item;
    }

    private Material speciesIcon(String entityKey) {
        Material egg = Material.matchMaterial(entityKey + "_SPAWN_EGG");
        return egg != null ? egg : Material.PAPER;
    }

    private Material activityIcon(LivestockRates.Activity activity) {
        return switch (activity) {
            case BREED -> Material.WHEAT;
            case RAISE -> Material.HAY_BLOCK;
            case SHEAR -> Material.SHEARS;
            case MILK -> Material.MILK_BUCKET;
            case EGGS -> Material.EGG;
            case SLAUGHTER -> Material.BEEF;
        };
    }
}
