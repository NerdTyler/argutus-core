package com.argutus.core.blueprint;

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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The /core blueprint menu GUI: the GUI leg of every blueprint
 * subcommand (house GUI + text parity, since 1.7.5). Capture marking,
 * the library, sharing, export/import, blueprint items and the
 * faction approval flows all live here, on the same module calls and
 * the same gates as BlueprintCommands:
 *
 * - the library shows only designs the viewer may access
 *   (BlueprintModule.accessibleTo - the sharing gate);
 * - sharing changes apply the text leg's author gate verbatim;
 * - approve/category/revoke require argutuscore.blueprint.approve,
 *   checked when the hub renders AND when an action lands;
 * - free-text inputs (point names, capture type/name, share codes,
 *   faction keys) are captured from chat via ChatPrompt; the ones
 *   the text leg reads as a single command token (point names,
 *   capture type/name, faction keys) are validated against
 *   BlueprintRules.tokenProblem before acting, so the GUI cannot
 *   mint a shape the text leg could never produce (1.7.6).
 *
 * GUI-flow fix pass (1.7.9): Capture checks the two-corners
 * precondition before asking its chat questions (S7); Revoke gets
 * a confirm screen like its Approve/Category siblings (S6); the
 * approval flows keep their context - Scope's Back and a completed
 * approval return to the approve-mode library for the same faction,
 * and Category stays on its screen (S8); and every view carries a
 * route back to the /core hub (S9).
 *
 * All clicks and drags are cancelled; buttons carry an action id in
 * their persistent data (house pattern).
 */
public final class BlueprintMenus implements Listener {

    private static final int SIZE = 54;
    private static final int PAGE_SIZE = 45;
    private static final int SLOT_PREV = 48;
    private static final int SLOT_BACK = 49;
    private static final int SLOT_NEXT = 50;
    private static final int SLOT_COREHUB = 52;
    private static final int SLOT_CLOSE = 53;

    private final BlueprintModule module;
    private final ChatPrompt prompt;
    private final NamespacedKey actionKey;

    public BlueprintMenus(BlueprintModule module, ChatPrompt prompt) {
        this.module = module;
        this.prompt = prompt;
        this.actionKey = new NamespacedKey(module.plugin(), "blueprint_action");
    }

    // ------------------------------------------------------------ opening

    public void open(Player player) {
        BlueprintHolder holder = new BlueprintHolder();
        Inventory inventory = Bukkit.createInventory(holder, SIZE, Component.text("Blueprints"));
        holder.setInventory(inventory);
        render(player, holder);
        player.openInventory(inventory);
    }

    private void render(Player player, BlueprintHolder holder) {
        switch (holder.view) {
            case HUB -> renderHub(player, holder);
            case LIBRARY -> renderLibrary(player, holder);
            case DETAIL -> renderDetail(player, holder);
            case SHARING -> renderSharing(player, holder);
            case SCOPE -> renderScope(player, holder);
            case CATEGORY -> renderCategory(player, holder);
            case REVOKE_LIST -> renderRevokeList(player, holder);
            case REVOKE_CONFIRM -> renderRevokeConfirm(player, holder);
            case IMPORT_FILES -> renderImportFiles(player, holder);
        }
        // The route back to the /core hub (GUI-flow S9).
        holder.getInventory().setItem(SLOT_COREHUB, button(Material.COMPASS, "corehub",
                "ArgutusCore hub", List.of("Back to the /core menu hub.")));
    }

    // ---------------------------------------------------------------- hub

    private void renderHub(Player player, BlueprintHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        boolean a = module.markA(player) != null;
        boolean b = module.markB(player) != null;
        inventory.setItem(4, item(Material.PAPER, "Capture state", List.of(
                "Corner A: " + (a ? "marked" : "not marked"),
                "Corner B: " + (b ? "marked" : "not marked"),
                "Functional points pending: " + module.pendingPointCount(player),
                "Library: " + accessible(player).size() + " design(s) you can access")));
        inventory.setItem(10, button(Material.STONE, "mark:a", "Mark corner A",
                List.of("At your current position (same as 'mark a').")));
        inventory.setItem(11, button(Material.STONE, "mark:b", "Mark corner B",
                List.of("At your current position (same as 'mark b').")));
        inventory.setItem(12, button(Material.REDSTONE_TORCH, "point", "Mark a functional point...",
                List.of("At your current position; you type the name in chat.",
                        "e.g. cells, classroom, altar (same as 'point <name>').")));
        inventory.setItem(13, button(Material.CHEST, "capture", "Capture the marked region...",
                List.of("You type the building type and the design name in chat.",
                        "Same as 'capture <type> <name>'.")));
        inventory.setItem(19, button(Material.BOOKSHELF, "library", "Browse the library",
                List.of("Every design you may access; click one for detail,",
                        "sharing, export and the blueprint item.")));
        inventory.setItem(20, button(Material.WRITTEN_BOOK, "import-code", "Import by share code...",
                List.of("You type the share code in chat (same as 'import <code>').")));
        inventory.setItem(21, button(Material.PAPER, "import-files", "Import from a file",
                List.of("Pick a file dropped in blueprints/imports/.",
                        "Same as 'importfile <filename>'.")));
        if (player.hasPermission("argutuscore.blueprint.approve")) {
            inventory.setItem(22, button(Material.EMERALD, "approve", "Approve a design...",
                    List.of("You type the faction key in chat, then pick the design",
                            "and the scope (same as 'approve <faction> <name> [once|library]').")));
            inventory.setItem(23, button(Material.LEVER, "category", "Category policy...",
                    List.of("Pre-approve or veto a whole building type for a faction",
                            "(same as 'category <faction> <type> <on|off>').")));
            inventory.setItem(24, button(Material.REDSTONE, "revoke", "Revoke an approval...",
                    List.of("You type the faction key in chat, then click an approval",
                            "to revoke it (same as 'revoke <faction> <name>').")));
        }
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    // ------------------------------------------------------------ library

    private List<Blueprint> accessible(Player player) {
        List<Blueprint> out = new ArrayList<>();
        for (Blueprint blueprint : module.store().all()) {
            if (module.accessibleTo(player, blueprint)) out.add(blueprint);
        }
        return out;
    }

    private void renderLibrary(Player player, BlueprintHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        // Browse mode is sharing-gated, like the text list. Approve
        // mode is not: the text approve resolves any design by name
        // (its gate is the approve permission), so the picker does too.
        List<Blueprint> all = holder.mode.equals("approve")
                ? module.store().all() : accessible(player);
        if (all.isEmpty()) {
            inventory.setItem(22, item(Material.GRAY_DYE, "The library is empty for you",
                    List.of("No designs you can access yet.")));
        }
        pageControls(inventory, holder, all.size());
        int start = holder.page * PAGE_SIZE;
        int slot = 0;
        for (int i = start; i < Math.min(all.size(), start + PAGE_SIZE); i++) {
            Blueprint blueprint = all.get(i);
            inventory.setItem(slot++, button(Material.PAPER, "lib:" + blueprint.id(),
                    blueprint.name(),
                    List.of("Type: " + blueprint.buildingType() + " · Sharing: " + blueprint.sharing(),
                            "by " + blueprint.authorName() + " · " + blueprint.blockMap().size() + " blocks",
                            holder.mode.equals("approve")
                                    ? "Click to approve for faction " + holder.faction + "."
                                    : "Click for detail.")));
        }
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "hub", "Back", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    // ------------------------------------------------------------- detail

    private Blueprint current(Player player, BlueprintHolder holder) {
        if (holder.blueprintId == null) return null;
        Blueprint blueprint = module.store().byId(holder.blueprintId);
        if (blueprint == null) return null;
        // The approval flow resolves designs the way text approve does
        // (any design; the permission is the gate). Every other view
        // is sharing-gated.
        if (holder.mode.equals("approve")) return blueprint;
        return module.accessibleTo(player, blueprint) ? blueprint : null;
    }

    private void renderDetail(Player player, BlueprintHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        Blueprint blueprint = current(player, holder);
        if (blueprint == null) {
            holder.view = BlueprintHolder.View.LIBRARY;
            renderLibrary(player, holder);
            return;
        }
        inventory.setItem(4, item(Material.PAPER,
                blueprint.name() + " (" + blueprint.id() + ")", detailLines(blueprint)));
        inventory.setItem(19, button(Material.PAPER, "get-item", "Get the blueprint item",
                List.of("Anyone who right-clicks it adds the design",
                        "to their library (same as 'item <name>').")));
        inventory.setItem(20, button(Material.WRITTEN_BOOK, "export", "Export - get a share code",
                List.of("Writes the export file and tells you the code",
                        "(same as 'export <name>').")));
        inventory.setItem(21, button(Material.SHIELD, "sharing", "Change sharing...",
                List.of("Currently " + blueprint.sharing() + ". The author (or an admin)",
                        "sets it, exactly as 'share <name> <level>' does.")));
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "library", "Back to the library", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    /** The same fields, in the same order, as the text leg's info output. */
    static List<String> detailLines(Blueprint blueprint) {
        List<String> lines = new ArrayList<>();
        int[] footprint = blueprint.footprint();
        lines.add("Type: " + blueprint.buildingType() + "   Sharing: " + blueprint.sharing()
                + "   Author: " + blueprint.authorName());
        lines.add("Footprint: " + footprint[0] + " x " + footprint[1] + " x " + footprint[2]
                + "   Blocks: " + blueprint.blockMap().size());
        lines.add("Palette: " + String.join(", ", blueprint.palette()));
        StringBuilder bill = new StringBuilder();
        for (Map.Entry<String, Integer> entry : blueprint.billOfMaterials().entrySet()) {
            if (bill.length() > 0) bill.append(", ");
            bill.append(entry.getKey()).append(" x").append(entry.getValue());
        }
        lines.add("Bill: " + bill);
        if (!blueprint.functionalPoints().isEmpty()) {
            lines.add("Points: " + blueprint.functionalPoints());
        }
        if (blueprint.note() != null) {
            lines.add("Note: " + blueprint.note());
        }
        lines.add("Checksum: " + blueprint.checksum());
        return lines;
    }

    // ------------------------------------------------------------ sharing

    private void renderSharing(Player player, BlueprintHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        Blueprint blueprint = current(player, holder);
        if (blueprint == null) {
            holder.view = BlueprintHolder.View.LIBRARY;
            renderLibrary(player, holder);
            return;
        }
        inventory.setItem(4, item(Material.PAPER, "Sharing: " + blueprint.name(),
                List.of("Currently " + blueprint.sharing() + ". Pick the new level.")));
        inventory.setItem(11, button(Material.IRON_DOOR, "share:PRIVATE", "PRIVATE",
                List.of("Owner only." + (blueprint.sharing() == Sharing.PRIVATE ? " (current)" : ""))));
        inventory.setItem(13, button(Material.SHIELD, "share:FACTION", "FACTION",
                List.of("The author's faction." + (blueprint.sharing() == Sharing.FACTION ? " (current)" : ""))));
        inventory.setItem(15, button(Material.LANTERN, "share:PUBLIC", "PUBLIC",
                List.of("Everyone." + (blueprint.sharing() == Sharing.PUBLIC ? " (current)" : ""))));
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "detail", "Back", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    // ----------------------------------------------------------- approvals

    private void renderScope(Player player, BlueprintHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        Blueprint blueprint = current(player, holder);
        if (blueprint == null) {
            holder.view = BlueprintHolder.View.HUB;
            renderHub(player, holder);
            return;
        }
        inventory.setItem(4, item(Material.PAPER, "Approve '" + blueprint.name() + "'",
                List.of("For faction " + holder.faction + ", at the design's current seal.")));
        inventory.setItem(11, button(Material.PAPER, "scope:once", "Approve ONCE",
                List.of("One build. A design edit makes the approval stale.")));
        inventory.setItem(15, button(Material.BOOK, "scope:library", "Approve for the LIBRARY",
                List.of("Stands until revoked. A design edit makes it stale.")));
        // Back returns to the approve-mode library the design was
        // picked from, not the hub (GUI-flow S8).
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "library",
                "Back to the design list", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    private void renderCategory(Player player, BlueprintHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        Boolean policy = module.store().approvals()
                .categoryPolicy(holder.faction, holder.categoryType);
        inventory.setItem(4, item(Material.PAPER,
                "Category " + holder.categoryType + " — faction " + holder.faction,
                List.of("Current policy: " + (policy == null ? "unset (per-design approvals rule)"
                        : policy ? "ON (pre-approved)" : "OFF (vetoed)"))));
        inventory.setItem(11, button(Material.EMERALD, "category:on", "Set ON (pre-approved)",
                List.of("Designs of this type need no per-design approval.")));
        inventory.setItem(15, button(Material.REDSTONE, "category:off", "Set OFF (vetoed)",
                List.of("No design of this type may be built by the faction.")));
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "hub", "Back", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    private void renderRevokeList(Player player, BlueprintHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        Map<String, ApprovalBook.Approval> approvals = module.store().approvals()
                .approvals().getOrDefault(holder.faction, Map.of());
        List<ApprovalBook.Approval> all = new ArrayList<>(approvals.values());
        if (all.isEmpty()) {
            inventory.setItem(22, item(Material.GRAY_DYE,
                    "Faction " + holder.faction + " has no approvals",
                    List.of("Nothing to revoke.")));
        }
        pageControls(inventory, holder, all.size());
        int start = holder.page * PAGE_SIZE;
        int slot = 0;
        for (int i = start; i < Math.min(all.size(), start + PAGE_SIZE); i++) {
            ApprovalBook.Approval approval = all.get(i);
            Blueprint blueprint = module.store().byId(approval.blueprintId());
            inventory.setItem(slot++, button(Material.PAPER, "revoke:" + approval.blueprintId(),
                    blueprint != null ? blueprint.name() : approval.blueprintId(),
                    List.of("Scope: " + approval.scope() + " · by " + approval.by(),
                            "Click to review, then confirm the revoke -",
                            "future builds lose eligibility.")));
        }
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "hub", "Back", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    /**
     * The revoke confirm screen (GUI-flow S6): revoking is the
     * destructive sibling of Approve (which gets the scope screen)
     * and Category (which gets the on/off screen), so it gets an
     * interstitial of its own instead of firing from the list.
     */
    private void renderRevokeConfirm(Player player, BlueprintHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        ApprovalBook.Approval approval = module.store().approvals()
                .approvals().getOrDefault(holder.faction, Map.of()).get(holder.revokeId);
        if (approval == null) {
            holder.view = BlueprintHolder.View.REVOKE_LIST;
            renderRevokeList(player, holder);
            return;
        }
        Blueprint blueprint = module.store().byId(approval.blueprintId());
        inventory.setItem(4, item(Material.PAPER,
                "Revoke '" + (blueprint != null ? blueprint.name() : approval.blueprintId()) + "'",
                List.of("Faction " + holder.faction + " · Scope: " + approval.scope()
                                + " · approved by " + approval.by(),
                        "Revoking ends the faction's eligibility for future builds",
                        "of this design. Builds in progress are unaffected.")));
        inventory.setItem(11, button(Material.REDSTONE, "revoke-confirm", "REVOKE this approval",
                List.of("This is the destructive step - there is no undo.")));
        inventory.setItem(15, button(Material.PAPER, "revoke-list", "Keep it - back to the list",
                List.of("Nothing changes.")));
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "revoke-list",
                "Back to the list", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    // -------------------------------------------------------------- import

    private List<String> importFileNames() {
        File dir = new File(module.blueprintsDir(), "imports");
        File[] files = dir.listFiles((d, name) -> name.toLowerCase().endsWith(".json"));
        if (files == null) return List.of();
        List<String> names = new ArrayList<>();
        for (File file : files) names.add(file.getName());
        names.sort(String::compareTo);
        return names;
    }

    private void renderImportFiles(Player player, BlueprintHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        List<String> names = importFileNames();
        if (names.isEmpty()) {
            inventory.setItem(22, item(Material.GRAY_DYE, "No import files",
                    List.of("Drop a blueprint .json in blueprints/imports/ first.")));
        }
        pageControls(inventory, holder, names.size());
        int start = holder.page * PAGE_SIZE;
        int slot = 0;
        for (int i = start; i < Math.min(names.size(), start + PAGE_SIZE); i++) {
            inventory.setItem(slot++, button(Material.PAPER, "file:" + names.get(i),
                    names.get(i), List.of("Click to import this file.")));
        }
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "hub", "Back", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    private void pageControls(Inventory inventory, BlueprintHolder holder, int total) {
        int pages = (total + PAGE_SIZE - 1) / PAGE_SIZE;
        if (pages <= 1) {
            holder.page = 0;
            return;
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
    }

    // --------------------------------------------------------------- clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof BlueprintHolder holder)) return;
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
        if (event.getInventory().getHolder() instanceof BlueprintHolder) {
            event.setCancelled(true);
        }
    }

    private void handle(Player player, BlueprintHolder holder, String action) {
        if (action.equals("close")) {
            player.closeInventory();
            return;
        }
        if (action.equals("corehub")) {
            player.closeInventory();
            if (!player.performCommand("core menu")) {
                tell(player, NamedTextColor.RED, "That action is unavailable right now.");
            }
            return;
        }
        if (action.equals("revoke-list")) {
            holder.view = BlueprintHolder.View.REVOKE_LIST;
            holder.page = 0;
            render(player, holder);
            return;
        }
        if (action.equals("hub")) {
            holder.view = BlueprintHolder.View.HUB;
            holder.mode = "browse";
            holder.page = 0;
            render(player, holder);
            return;
        }
        if (action.equals("prev") || action.equals("next")) {
            holder.page += action.equals("next") ? 1 : -1;
            if (holder.page < 0) holder.page = 0;
            render(player, holder);
            return;
        }
        switch (holder.view) {
            case HUB -> handleHub(player, holder, action);
            case LIBRARY -> {
                if (action.equals("library")) return; // not a library-screen action
                if (action.startsWith("lib:")) {
                    holder.blueprintId = action.substring("lib:".length());
                    holder.page = 0;
                    holder.view = holder.mode.equals("approve")
                            ? BlueprintHolder.View.SCOPE : BlueprintHolder.View.DETAIL;
                    render(player, holder);
                }
            }
            case DETAIL -> handleDetail(player, holder, action);
            case SHARING -> {
                if (action.equals("detail")) {
                    holder.view = BlueprintHolder.View.DETAIL;
                    render(player, holder);
                } else if (action.startsWith("share:")) {
                    applySharing(player, holder, action.substring("share:".length()));
                }
            }
            case SCOPE -> {
                if (action.equals("library")) {
                    holder.view = BlueprintHolder.View.LIBRARY;
                    holder.page = 0;
                    render(player, holder);
                } else if (action.startsWith("scope:")) {
                    applyScope(player, holder, action.substring("scope:".length()));
                }
            }
            case CATEGORY -> {
                if (action.startsWith("category:")) applyCategory(player, holder, action.substring("category:".length()));
            }
            case REVOKE_LIST -> {
                if (action.startsWith("revoke:")) {
                    // The list click only opens the confirm screen;
                    // the revoke itself fires there (GUI-flow S6).
                    holder.revokeId = action.substring("revoke:".length());
                    holder.view = BlueprintHolder.View.REVOKE_CONFIRM;
                    render(player, holder);
                }
            }
            case REVOKE_CONFIRM -> {
                if (action.equals("revoke-confirm") && holder.revokeId != null) {
                    holder.view = BlueprintHolder.View.REVOKE_LIST;
                    applyRevoke(player, holder, holder.revokeId);
                    holder.revokeId = null;
                }
            }
            case IMPORT_FILES -> {
                if (action.startsWith("file:")) importFile(player, action.substring("file:".length()));
            }
        }
    }

    private void handleHub(Player player, BlueprintHolder holder, String action) {
        switch (action) {
            case "mark:a" -> {
                module.mark(player, true);
                tell(player, NamedTextColor.GREEN, "Corner A marked at your position.");
                render(player, holder);
            }
            case "mark:b" -> {
                module.mark(player, false);
                tell(player, NamedTextColor.GREEN, "Corner B marked at your position.");
                render(player, holder);
            }
            case "point" -> {
                player.closeInventory();
                prompt.ask(player, "Name the functional point (e.g. cells, classroom, altar):", answer -> {
                    if (answer != null && requireToken(player, "point name", answer)) {
                        module.markPoint(player, answer);
                        tell(player, NamedTextColor.GREEN, "Functional point '"
                                + answer.toLowerCase() + "' marked here; it will be saved "
                                + "with your next capture.");
                    }
                    open(player);
                });
            }
            case "capture" -> {
                // The corners precondition is checked BEFORE the two
                // chat questions (GUI-flow S7): the hub already knows
                // the mark state, so a player with no marks is refused
                // here instead of typing two answers first.
                if (module.markA(player) == null || module.markB(player) == null) {
                    tell(player, NamedTextColor.RED, "Mark two corners first: use "
                            + "'Mark corner A' and 'Mark corner B' above (same as "
                            + "'mark a' and 'mark b'), then capture.");
                    return;
                }
                if (!module.markA(player).getWorld().equals(module.markB(player).getWorld())) {
                    tell(player, NamedTextColor.RED,
                            "Both marks must be in the same world - re-mark one corner here.");
                    return;
                }
                player.closeInventory();
                prompt.ask(player, "Building type for the capture (GENERIC, SCHOOL, PRISON, JAIL, TEMPLE, ...):",
                        type -> {
                            if (type == null || !requireToken(player, "building type", type)) {
                                open(player);
                                return;
                            }
                            prompt.ask(player, "Name the design:", name -> {
                                if (name != null && requireToken(player, "design name", name)) {
                                    String result = module.capture(player, type, name);
                                    tell(player, result.startsWith("Captured")
                                            ? NamedTextColor.GREEN : NamedTextColor.RED, result);
                                }
                                open(player);
                            });
                        });
            }
            case "library" -> {
                holder.view = BlueprintHolder.View.LIBRARY;
                holder.mode = "browse";
                holder.page = 0;
                render(player, holder);
            }
            case "import-code" -> {
                player.closeInventory();
                prompt.ask(player, "Paste the share code:", code -> {
                    if (code != null) importByCode(player, code);
                    open(player);
                });
            }
            case "import-files" -> {
                holder.view = BlueprintHolder.View.IMPORT_FILES;
                holder.page = 0;
                render(player, holder);
            }
            case "approve" -> {
                if (!requireApprover(player)) return;
                player.closeInventory();
                prompt.ask(player, "Faction key to approve a design for:", faction -> {
                    if (faction == null || !requireToken(player, "faction key", faction)) {
                        open(player);
                        return;
                    }
                    BlueprintHolder next = new BlueprintHolder();
                    next.view = BlueprintHolder.View.LIBRARY;
                    next.mode = "approve";
                    next.faction = faction;
                    Inventory inventory = Bukkit.createInventory(next, SIZE,
                            Component.text("Blueprints"));
                    next.setInventory(inventory);
                    render(player, next);
                    player.openInventory(inventory);
                });
            }
            case "category" -> {
                if (!requireApprover(player)) return;
                player.closeInventory();
                prompt.ask(player, "Faction key for the category policy:", faction -> {
                    if (faction == null || !requireToken(player, "faction key", faction)) {
                        open(player);
                        return;
                    }
                    prompt.ask(player, "Building type (GENERIC, SCHOOL, PRISON, JAIL, TEMPLE, ...):",
                            type -> {
                                if (type == null || !requireToken(player, "building type", type)) {
                                    open(player);
                                    return;
                                }
                                BlueprintHolder next = new BlueprintHolder();
                                next.view = BlueprintHolder.View.CATEGORY;
                                next.faction = faction;
                                next.categoryType = type.toUpperCase();
                                Inventory inventory = Bukkit.createInventory(next, SIZE,
                                        Component.text("Blueprints"));
                                next.setInventory(inventory);
                                render(player, next);
                                player.openInventory(inventory);
                            });
                });
            }
            case "revoke" -> {
                if (!requireApprover(player)) return;
                player.closeInventory();
                prompt.ask(player, "Faction key to revoke an approval from:", faction -> {
                    if (faction == null || !requireToken(player, "faction key", faction)) {
                        open(player);
                        return;
                    }
                    BlueprintHolder next = new BlueprintHolder();
                    next.view = BlueprintHolder.View.REVOKE_LIST;
                    next.faction = faction;
                    Inventory inventory = Bukkit.createInventory(next, SIZE,
                            Component.text("Blueprints"));
                    next.setInventory(inventory);
                    render(player, next);
                    player.openInventory(inventory);
                });
            }
            default -> {
                // Unknown tag: the click was already cancelled; do nothing.
            }
        }
    }

    private void handleDetail(Player player, BlueprintHolder holder, String action) {
        Blueprint blueprint = current(player, holder);
        if (blueprint == null) {
            holder.view = BlueprintHolder.View.LIBRARY;
            render(player, holder);
            return;
        }
        switch (action) {
            case "library" -> {
                holder.view = BlueprintHolder.View.LIBRARY;
                holder.page = 0;
                render(player, holder);
            }
            case "get-item" -> {
                player.getInventory().addItem(module.blueprintItem(blueprint)).values()
                        .forEach(leftover -> player.getWorld()
                                .dropItemNaturally(player.getLocation(), leftover));
                tell(player, NamedTextColor.GREEN, "Here is the blueprint item for '"
                        + blueprint.name() + "'. Anyone who right-clicks it adds the design "
                        + "to their library.");
            }
            case "export" -> {
                try {
                    String code = module.export(blueprint);
                    tell(player, NamedTextColor.GREEN, "Exported '" + blueprint.name()
                            + "'. Share code: " + code + " (file blueprints/exports/" + code
                            + ".json). Anyone with the file can /core blueprint import " + code
                            + " on this server, or drop it in blueprints/imports/ elsewhere.");
                } catch (IOException e) {
                    tell(player, NamedTextColor.RED, "Export failed: " + e.getMessage());
                }
            }
            case "sharing" -> {
                holder.view = BlueprintHolder.View.SHARING;
                render(player, holder);
            }
            default -> {
                // Unknown tag: nothing.
            }
        }
    }

    /** The text leg's author gate, verbatim (BlueprintCommands.share). */
    private void applySharing(Player player, BlueprintHolder holder, String level) {
        Blueprint blueprint = current(player, holder);
        if (blueprint == null) return;
        Sharing sharing = Sharing.parse(level);
        if (sharing == null) return;
        if (!blueprint.isStock()
                && !player.getUniqueId().toString().equals(blueprint.authorUuid())
                && !player.hasPermission("argutuscore.admin")) {
            tell(player, NamedTextColor.RED, "Only the author can change a blueprint's sharing.");
            holder.view = BlueprintHolder.View.DETAIL;
            render(player, holder);
            return;
        }
        blueprint.setSharing(sharing);
        module.store().save();
        tell(player, NamedTextColor.GREEN,
                "'" + blueprint.name() + "' is now shared as " + sharing + ".");
        holder.view = BlueprintHolder.View.DETAIL;
        render(player, holder);
    }

    private void applyScope(Player player, BlueprintHolder holder, String scopeText) {
        if (!requireApprover(player)) return;
        Blueprint blueprint = current(player, holder);
        if (blueprint == null) return;
        ApprovalBook.Scope scope = scopeText.equals("once")
                ? ApprovalBook.Scope.ONE_BUILD : ApprovalBook.Scope.LIBRARY;
        module.store().approvals().recordApproval(new ApprovalBook.Approval(
                holder.faction, blueprint.id(), scope, player.getName(),
                System.currentTimeMillis(), blueprint.checksum()));
        module.store().save();
        tell(player, NamedTextColor.GREEN, "Approved '" + blueprint.name() + "' for faction "
                + holder.faction + " (" + scope + ", seal "
                + blueprint.checksum().substring(0, 8) + "...). If the design changes, this "
                + "approval goes stale and must be renewed.");
        // Back to the approve-mode library for the SAME faction
        // (GUI-flow S8): approving a second design no longer means
        // re-clicking Approve and re-typing the faction key.
        holder.view = BlueprintHolder.View.LIBRARY;
        holder.page = 0;
        render(player, holder);
    }

    private void applyCategory(Player player, BlueprintHolder holder, String onOff) {
        if (!requireApprover(player)) return;
        boolean on = onOff.equals("on");
        module.store().approvals().setCategoryPolicy(holder.faction, holder.categoryType, on);
        module.store().save();
        tell(player, NamedTextColor.GREEN, "Faction " + holder.faction + ": category "
                + holder.categoryType + " is now " + (on ? "ON (pre-approved)" : "OFF (vetoed)") + ".");
        // Stay on the category screen (GUI-flow S8): it re-renders
        // with the new policy, keeping the faction/type context.
        render(player, holder);
    }

    private void applyRevoke(Player player, BlueprintHolder holder, String blueprintId) {
        if (!requireApprover(player)) return;
        Blueprint blueprint = module.store().byId(blueprintId);
        boolean removed = module.store().approvals().revoke(holder.faction, blueprintId);
        module.store().save();
        tell(player, removed ? NamedTextColor.GREEN : NamedTextColor.GRAY, removed
                ? "Approval of '" + (blueprint != null ? blueprint.name() : blueprintId)
                + "' for faction " + holder.faction + " revoked; future NPC builds lose "
                + "eligibility (builds in progress are unaffected)."
                : "Faction " + holder.faction + " had no approval of '"
                + (blueprint != null ? blueprint.name() : blueprintId) + "' to revoke.");
        render(player, holder);
    }

    // -------------------------------------------------------------- imports

    private void importByCode(Player player, String rawCode) {
        String code = rawCode.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        File file = new File(new File(module.blueprintsDir(), "exports"), code + ".json");
        importFromFile(player, file, "share code " + code);
    }

    private void importFile(Player player, String filename) {
        if (filename.contains("/") || filename.contains("\\") || filename.contains("..")) {
            tell(player, NamedTextColor.RED, "Filename only - no paths.");
            return;
        }
        File file = new File(new File(module.blueprintsDir(), "imports"), filename);
        importFromFile(player, file, "file " + filename);
    }

    private void importFromFile(Player player, File file, String what) {
        if (!file.exists()) {
            tell(player, NamedTextColor.RED,
                    "No blueprint found for " + what + " (" + file.getPath() + ").");
            return;
        }
        try {
            String result = module.importJson(Files.readString(file.toPath(), StandardCharsets.UTF_8));
            boolean ok = result.startsWith("Imported") || result.contains("already in the library");
            tell(player, ok ? NamedTextColor.GREEN : NamedTextColor.RED, result);
        } catch (IOException e) {
            tell(player, NamedTextColor.RED, "Import failed: " + e.getMessage());
        }
    }

    /**
     * The single-token rule the text leg enforces by construction
     * (1.7.6 parity mop-up, re-audit NEW-2): command arguments are
     * split on whitespace, so a point name, a capture type or name,
     * or an approval faction key is always one token. A chat-prompt
     * answer that breaks the rule is refused here, with the reason,
     * so the GUI cannot mint a shape the text commands could never
     * produce or address. The text leg is NOT loosened to match.
     */
    private boolean requireToken(Player player, String what, String value) {
        String problem = BlueprintRules.tokenProblem(value);
        if (problem == null) return true;
        tell(player, NamedTextColor.RED, "That " + what + " won't work: " + problem + ". "
                + "The text commands read a single word here, so the menu holds "
                + "the same line - use one word, no spaces.");
        return false;
    }

    /** The same permission gate the text leg's approval commands use. */
    private boolean requireApprover(Player player) {
        if (player.hasPermission("argutuscore.blueprint.approve")) return true;
        tell(player, NamedTextColor.RED, "You do not have permission to manage blueprint "
                + "approvals (faction leaders, regents and build-authority roles do).");
        return false;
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

    private void tell(Player player, NamedTextColor color, String message) {
        player.sendMessage(Component.text(message, color));
    }
}
