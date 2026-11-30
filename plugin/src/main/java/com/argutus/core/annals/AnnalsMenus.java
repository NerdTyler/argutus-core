package com.argutus.core.annals;

import com.argutus.core.ArgutusCore;
import com.argutus.core.module.ChatPrompt;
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
 * The /annals GUI (FA-CORE-2, 1.7.8): the panel leg the chronicle
 * lacked. The Latest view renders the SAME read query the chat
 * and book legs answer (store.recent(LATEST_COUNT)); the admin
 * actions ride along as dispatches of the text commands
 * themselves - Export runs /annals export, and the Correct flow
 * (entry picker + a ChatPrompt for the note) runs
 * /annals correct <id> <text> - so the argutuscore.admin gate in
 * AnnalsCommands binds at execution on this leg exactly as on
 * the text leg. The admin buttons render for admins only, the
 * completer's courtesy; the gate is the handler.
 *
 * The store stays append-only: this panel has no edit or delete
 * action, and a correction is the text leg's appended CORRECTION
 * entry - the original stands.
 *
 * All clicks and drags are cancelled; buttons carry an action id
 * in their persistent data (house pattern).
 */
public final class AnnalsMenus implements Listener {

    private static final int SIZE = 54;
    private static final int PAGE_SIZE = 45;
    private static final int SLOT_PREV = 48;
    private static final int SLOT_BACK = 49;
    private static final int SLOT_NEXT = 50;
    private static final int SLOT_COREHUB = 52;
    private static final int SLOT_CLOSE = 53;

    /** The admin permission both /annals admin legs gate on. */
    static final String ADMIN_PERMISSION = "argutuscore.admin";

    private final ArgutusCore plugin;
    private final AnnalsModule module;
    private final ChatPrompt prompt;
    private final NamespacedKey actionKey;

    public AnnalsMenus(ArgutusCore plugin, AnnalsModule module, ChatPrompt prompt) {
        this.plugin = plugin;
        this.module = module;
        this.prompt = prompt;
        this.actionKey = new NamespacedKey(plugin, "annals_action");
    }

    // ------------------------------------------------------------ opening

    public void open(Player player) {
        AnnalsHolder holder = new AnnalsHolder();
        Inventory inventory = Bukkit.createInventory(holder, SIZE,
                Component.text("Annals - Latest"));
        holder.setInventory(inventory);
        render(player, holder);
        player.openInventory(inventory);
    }

    private void render(Player player, AnnalsHolder holder) {
        switch (holder.view) {
            case LATEST -> renderLatest(player, holder);
            case ENTRIES -> renderEntries(player, holder);
        }
        // The route back to the /core hub (GUI-flow S9).
        holder.getInventory().setItem(SLOT_COREHUB, button(Material.COMPASS, "corehub",
                "ArgutusCore hub", List.of("Back to the /core menu hub.")));
    }

    // ---------------------------------------------------------------- views

    private void renderLatest(Player player, AnnalsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        List<Map<String, Object>> latest = module.store().recent(AnnalsCommands.LATEST_COUNT);
        if (latest.isEmpty()) {
            inventory.setItem(22, item(Material.GRAY_DYE, "No entries yet",
                    List.of("The chronicle opens with the first recorded event.")));
        }
        int slot = 0;
        for (Map<String, Object> entry : latest) {
            inventory.setItem(slot++, item(Material.WRITTEN_BOOK,
                    "[" + entry.get("id") + " · " + entry.get("type") + "]",
                    wrap(String.valueOf(entry.get("text")))));
        }
        inventory.setItem(45, button(Material.BOOK, "book", "Take the book",
                List.of("The latest entries as a book item -",
                        "the /annals book command.")));
        if (!player.hasPermission(ADMIN_PERMISSION)) {
            // The latest-12 reach is signposted, not silent
            // (GUI-flow S10): both legs cap a non-admin's view at
            // the latest 12 by design - the full chronicle is an
            // admin surface (Correct picker / Export) on both legs.
            inventory.setItem(49, item(Material.PAPER, "About this view",
                    List.of("This panel shows the latest " + AnnalsCommands.LATEST_COUNT
                                    + " entries - the same reach /annals gives.",
                            "The full chronicle is kept server-side;",
                            "admins browse all of it (Correct / Export).")));
        }
        if (player.hasPermission(ADMIN_PERMISSION)) {
            inventory.setItem(47, button(Material.PAPER, "export", "Export JSON",
                    List.of("Admin: write the full chronicle to",
                            "annals-export.json - the /annals",
                            "export command.")));
            inventory.setItem(48, button(Material.WRITABLE_BOOK, "correct-mode",
                    "Correct an entry...",
                    List.of("Admin: pick an entry and append a",
                            "correction - the /annals correct",
                            "command. The original stands.")));
        }
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    private void renderEntries(Player player, AnnalsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        // Newest first, the order an admin correcting recent
        // history thinks in; the picker covers the handler's full
        // reach (any entry id), paginated - no silent cap.
        List<Map<String, Object>> entries = new ArrayList<>(module.store().entries());
        java.util.Collections.reverse(entries);
        if (entries.isEmpty()) {
            inventory.setItem(22, item(Material.GRAY_DYE, "No entries yet", List.of()));
        }
        int start = pageStart(inventory, holder, entries.size());
        int slot = 0;
        for (int i = start; i < Math.min(entries.size(), start + PAGE_SIZE); i++) {
            Map<String, Object> entry = entries.get(i);
            List<String> lore = wrap(String.valueOf(entry.get("text")));
            lore.add("Click to append a correction to this entry.");
            inventory.setItem(slot++, button(Material.WRITTEN_BOOK,
                    "correct:" + entry.get("id"),
                    "[" + entry.get("id") + " · " + entry.get("type") + "]", lore));
        }
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "latest", "Back", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    /** Renders prev/next + a page tag when needed; returns the page's first index. */
    private int pageStart(Inventory inventory, AnnalsHolder holder, int total) {
        int pages = (total + PAGE_SIZE - 1) / PAGE_SIZE;
        if (pages <= 1) {
            holder.page = 0;
            return 0;
        }
        holder.page = Math.max(0, Math.min(holder.page, pages - 1));
        if (holder.page > 0) {
            inventory.setItem(SLOT_PREV, button(Material.ARROW, "prev", "Previous page", List.of()));
        }
        if (holder.page < pages - 1) {
            inventory.setItem(SLOT_NEXT, button(Material.ARROW, "next", "Next page", List.of()));
        }
        inventory.setItem(46, item(Material.PAPER,
                "Page " + (holder.page + 1) + " of " + pages, List.of()));
        return holder.page * PAGE_SIZE;
    }

    /** Splits an entry's text into lore-sized lines on word boundaries. */
    private static List<String> wrap(String text) {
        List<String> lines = new ArrayList<>();
        String remaining = text == null ? "" : text.trim();
        while (remaining.length() > 48) {
            int cut = remaining.lastIndexOf(' ', 48);
            if (cut <= 0) cut = 48;
            lines.add(remaining.substring(0, cut).trim());
            remaining = remaining.substring(cut).trim();
        }
        if (!remaining.isEmpty() || lines.isEmpty()) lines.add(remaining);
        return lines;
    }

    // --------------------------------------------------------------- clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof AnnalsHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String action = clicked.getItemMeta().getPersistentDataContainer()
                .get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        handle(player, holder, action);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof AnnalsHolder) {
            event.setCancelled(true);
        }
    }

    private void handle(Player player, AnnalsHolder holder, String action) {
        switch (action) {
            case "close" -> player.closeInventory();
            case "corehub" -> {
                player.closeInventory();
                dispatch(player, "core menu");
            }
            case "latest" -> {
                holder.view = AnnalsHolder.View.LATEST;
                holder.page = 0;
                render(player, holder);
            }
            case "prev", "next" -> {
                holder.page += action.equals("next") ? 1 : -1;
                if (holder.page < 0) holder.page = 0;
                render(player, holder);
            }
            case "book" -> {
                player.closeInventory();
                dispatch(player, "annals book");
            }
            case "export" -> {
                player.closeInventory();
                dispatch(player, "annals export");
            }
            case "correct-mode" -> {
                holder.view = AnnalsHolder.View.ENTRIES;
                holder.page = 0;
                render(player, holder);
            }
            default -> {
                if (action.startsWith("correct:")) {
                    String entryId = action.substring("correct:".length());
                    player.closeInventory();
                    prompt.ask(player, "Correction for " + entryId
                            + " (the original stands - your note is appended):", answer -> {
                        if (answer != null) {
                            dispatch(player, "annals correct " + entryId + " " + answer);
                        }
                        open(player);
                    });
                }
            }
        }
    }

    /**
     * Runs the module's own text command as the player (the house
     * pattern): AnnalsCommands does the real work - same store,
     * same admin gate, same messages.
     */
    private void dispatch(Player player, String command) {
        if (!player.performCommand(command)) {
            player.sendMessage(Component.text(
                    "That action is unavailable right now.", NamedTextColor.RED));
        }
    }

    // ---------------------------------------------------------------- items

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
}
