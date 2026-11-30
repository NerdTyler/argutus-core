package com.argutus.core.market;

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

/**
 * The market chest GUI: a Sell view over the player's own inventory and
 * a paginated Buy view over the materials DivinityEconomy trades.
 *
 * The GUI never touches money or items itself. Every click dispatches
 * DivinityEconomy's own command as the player (/sell, /buy, /sellall),
 * so DE's stock, inflation and permissions decide what actually happens
 * and DE's chat output confirms the real amount.
 *
 * Since 1.5.1 the GUI also shows DE's live prices when PlaceholderAPI
 * is installed and `market.show-prices` is on: each render resolves
 * DE's placeholders once for the items on screen (see {@link DePrices})
 * and labels items with the current unit price and click totals. DE's
 * prices float, so the figures are the market's as of opening the
 * menu - a footer in the control row says exactly that. When prices
 * are unavailable (no PlaceholderAPI, toggle off, or a placeholder
 * does not resolve) the item falls back to the 1.5.0 labels: the price
 * is set by the market at sale, and DE confirms the amount in chat.
 *
 * GUI-flow fix pass (1.7.9): "Sell EVERYTHING" and a shift-click
 * sell-all of one line are two-click arms - the first click arms
 * and re-renders in the armed state, the second sells (S6) - and
 * the panel carries a route back to the /core hub (S9).
 *
 * All clicks and drags in the GUI are cancelled; buttons are tagged
 * with an action id in their persistent data (house pattern).
 */
public final class MarketMenus implements Listener {

    private static final int SIZE = 54;
    private static final int CONTROL_ROW = 45;
    private static final int SLOT_TOGGLE = 45;
    private static final int SLOT_PREV = 48;
    private static final int SLOT_CENTER = 49;
    private static final int SLOT_NEXT = 50;
    private static final int SLOT_COREHUB = 52;
    private static final int SLOT_CLOSE = 53;

    private static final String PRICE_NOTE_1 = "Price is set by the market at sale.";
    private static final String PRICE_NOTE_2 = "DivinityEconomy confirms the amount in chat.";
    private static final String PRICE_FOOTER =
            "Prices: live from the market, as of opening this menu.";

    private final MarketModule module;
    private final NamespacedKey actionKey;

    public MarketMenus(MarketModule module, NamespacedKey actionKey) {
        this.module = module;
        this.actionKey = actionKey;
    }

    // ------------------------------------------------------------ opening

    /** Opens the market on the Sell view, or explains why it cannot open. */
    public void open(Player player) {
        if (!module.dePresent()) {
            player.sendMessage(Component.text(
                    "The market is unavailable: DivinityEconomy is not running on this server.",
                    NamedTextColor.RED));
            return;
        }
        MarketHolder holder = new MarketHolder(MarketHolder.View.SELL);
        Inventory inventory = Bukkit.createInventory(holder, SIZE,
                Component.text("Market - Sell"));
        holder.setInventory(inventory);
        render(player, holder);
        player.openInventory(inventory);
    }

    // ------------------------------------------------------------ rendering

    private void render(Player player, MarketHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        // Prices resolve once per render, bound to the viewing player:
        // the Sell view prices only what the player carries, the Buy
        // view only the visible page.
        DePrices prices = module.pricesFor(player);
        if (holder.view == MarketHolder.View.SELL) {
            renderSell(player, holder, inventory, prices);
        } else {
            renderBuy(player, holder, inventory, prices);
        }
        renderControls(player, holder, inventory, prices.available() && module.pricesEnabled());
        // The route back to the /core hub (GUI-flow S9).
        inventory.setItem(SLOT_COREHUB, labelled(Material.COMPASS, "ArgutusCore hub",
                List.of("Back to the /core menu hub."), "corehub"));
    }

    private void renderSell(Player player, MarketHolder holder, Inventory inventory,
                            DePrices prices) {
        List<MarketMath.InventoryLine> lines = sellLines(player);
        if (lines.isEmpty()) {
            inventory.setItem(22, labelled(Material.GRAY_DYE, "Nothing to sell",
                    List.of("Tradeable items you are carrying", "will appear here."), null));
            return;
        }
        // Same paging the Buy view uses: every carried line is
        // reachable, 45 to a page, prev/next in the control row.
        holder.page = MarketMath.clampPage(holder.page, lines.size());
        int start = MarketMath.pageStart(holder.page);
        int end = MarketMath.pageEnd(holder.page, lines.size());
        int slot = 0;
        for (int i = start; i < end; i++) {
            MarketMath.InventoryLine line = lines.get(i);
            Material material = Material.matchMaterial(line.material());
            if (material == null) continue;
            int clickAmount = MarketMath.sellStackAmount(line.total(), material.getMaxStackSize());
            DePrices.Quote quote = prices.sellQuote(line.material(), clickAmount, line.total());
            ItemStack stack = new ItemStack(material, MarketMath.displayAmount(line.total()));
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                meta.displayName(Component.text(MarketMath.prettyName(line.material()),
                        NamedTextColor.WHITE));
                List<Component> lore = new ArrayList<>();
                lore.add(Component.text("You have: " + line.total(), NamedTextColor.GRAY));
                lore.addAll(priceLore(DePrices.sellLines(quote, clickAmount, line.total())));
                if (line.material().equals(holder.lineArmMaterial) && holder.lineArm.armed()) {
                    lore.add(Component.text("ARMED - shift-click again to sell all "
                            + line.total() + ".", NamedTextColor.YELLOW));
                }
                if (!quote.hasAnyPrice()) {
                    lore.add(Component.text(PRICE_NOTE_1, NamedTextColor.DARK_GRAY));
                    lore.add(Component.text(PRICE_NOTE_2, NamedTextColor.DARK_GRAY));
                }
                meta.lore(lore);
                stack.setItemMeta(meta);
            }
            inventory.setItem(slot++, stack);
        }
    }

    private void renderBuy(Player player, MarketHolder holder, Inventory inventory,
                           DePrices prices) {
        List<String> tradeables = module.tradeables();
        holder.page = MarketMath.clampPage(holder.page, tradeables.size());
        int start = MarketMath.pageStart(holder.page);
        int end = MarketMath.pageEnd(holder.page, tradeables.size());
        int slot = 0;
        for (int i = start; i < end; i++) {
            Material material = Material.matchMaterial(tradeables.get(i));
            if (material == null) continue;
            DePrices.Quote quote = prices.buyQuote(material.name(), material.getMaxStackSize());
            ItemStack stack = new ItemStack(material, 1);
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                meta.displayName(Component.text(MarketMath.prettyName(material.name()),
                        NamedTextColor.WHITE));
                List<Component> lore = new ArrayList<>(
                        priceLore(DePrices.buyLines(quote, material.getMaxStackSize())));
                if (!quote.hasAnyPrice()) {
                    lore.add(Component.text(PRICE_NOTE_1, NamedTextColor.DARK_GRAY));
                    lore.add(Component.text(PRICE_NOTE_2, NamedTextColor.DARK_GRAY));
                }
                meta.lore(lore);
                stack.setItemMeta(meta);
            }
            inventory.setItem(slot++, stack);
        }
    }

    /** Colors price lore: the "Sell price:"/"Buy price:" line green,
     *  the click lines yellow (as the click hints were in 1.5.0). */
    private List<Component> priceLore(List<String> lines) {
        List<Component> lore = new ArrayList<>();
        for (String line : lines) {
            NamedTextColor color = line.contains(" price: ")
                    ? NamedTextColor.GREEN : NamedTextColor.YELLOW;
            lore.add(Component.text(line, color));
        }
        return lore;
    }

    private void renderControls(Player player, MarketHolder holder, Inventory inventory,
                                boolean priced) {
        if (holder.view == MarketHolder.View.SELL) {
            inventory.setItem(SLOT_TOGGLE, labelled(Material.EMERALD, "Buy items",
                    List.of("Browse everything the market sells."), "toggle"));
            List<String> sellAllLore = new ArrayList<>(List.of(
                    "Sells every tradeable item you carry.",
                    "Runs DivinityEconomy's /sellall.",
                    holder.sellAllArm.armed()
                            ? "ARMED - click again to sell everything."
                            : "Two clicks: the first arms, the second sells."));
            if (priced) sellAllLore.add(PRICE_FOOTER);
            int sellPages = MarketMath.pageCount(sellLines(player).size());
            if (sellPages > 1) {
                sellAllLore.add("Page " + (holder.page + 1) + " of " + sellPages + ".");
                if (holder.page > 0) {
                    inventory.setItem(SLOT_PREV, labelled(Material.ARROW, "Previous page",
                            List.of(), "prev"));
                }
                if (holder.page < sellPages - 1) {
                    inventory.setItem(SLOT_NEXT, labelled(Material.ARROW, "Next page",
                            List.of(), "next"));
                }
            }
            inventory.setItem(SLOT_CENTER, labelled(Material.GOLD_INGOT,
                    holder.sellAllArm.armed() ? "Click again to SELL EVERYTHING" : "Sell EVERYTHING",
                    sellAllLore, "sellall"));
        } else {
            inventory.setItem(SLOT_TOGGLE, labelled(Material.CHEST, "Sell items",
                    List.of("Sell from your own inventory."), "toggle"));
            int pages = MarketMath.pageCount(module.tradeables().size());
            if (pages > 1) {
                if (holder.page > 0) {
                    inventory.setItem(SLOT_PREV, labelled(Material.ARROW, "Previous page",
                            List.of(), "prev"));
                }
                if (holder.page < pages - 1) {
                    inventory.setItem(SLOT_NEXT, labelled(Material.ARROW, "Next page",
                            List.of(), "next"));
                }
                inventory.setItem(SLOT_CENTER, labelled(Material.PAPER,
                        "Page " + (holder.page + 1) + " of " + pages,
                        priced ? List.of(PRICE_FOOTER) : List.of(), null));
            } else if (priced) {
                inventory.setItem(SLOT_CENTER, labelled(Material.PAPER, "Market",
                        List.of(PRICE_FOOTER), null));
            }
        }
        inventory.setItem(SLOT_CLOSE, labelled(Material.BARRIER, "Close", List.of(), "close"));
    }

    private ItemStack labelled(Material material, String name, List<String> lore, String action) {
        ItemStack stack = new ItemStack(material, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.WHITE));
            List<Component> lines = new ArrayList<>();
            for (String line : lore) {
                lines.add(Component.text(line, NamedTextColor.GRAY));
            }
            if (!lines.isEmpty()) meta.lore(lines);
            if (action != null) {
                meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    // ------------------------------------------------------------ sell data

    /** The player's carried items as aggregated lines, filtered to the
     *  discovered tradeable set when one is known. */
    private List<MarketMath.InventoryLine> sellLines(Player player) {
        List<MarketMath.StackLine> stacks = new ArrayList<>();
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack != null && !stack.getType().isAir()) {
                stacks.add(new MarketMath.StackLine(stack.getType().name(), stack.getAmount()));
            }
        }
        List<MarketMath.InventoryLine> lines = MarketMath.aggregate(stacks);
        List<String> tradeables = module.tradeables();
        if (!tradeables.isEmpty()) {
            lines.removeIf(line -> !tradeables.contains(line.material()));
        }
        return lines;
    }

    private int carriedAmount(Player player, Material material) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack != null && stack.getType() == material) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    // ------------------------------------------------------------ clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof MarketHolder holder)) {
            return;
        }
        // Nothing moves in a shop GUI, ever: every click is cancelled and
        // the actions below are the only effects a click can have.
        event.setCancelled(true);
        if (event.getClickedInventory() == null
                || event.getClickedInventory() != holder.getInventory()) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;

        int slot = event.getSlot();
        if (slot >= CONTROL_ROW) {
            handleControl(player, holder, clicked);
        } else if (holder.view == MarketHolder.View.SELL) {
            handleSellClick(player, holder, clicked, event.isShiftClick());
        } else {
            handleBuyClick(player, holder, clicked, event.isShiftClick());
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof MarketHolder) {
            event.setCancelled(true);
        }
    }

    private void handleControl(Player player, MarketHolder holder, ItemStack clicked) {
        ItemMeta meta = clicked.getItemMeta();
        if (meta == null) return;
        String action = meta.getPersistentDataContainer()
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
            case "sellall" -> {
                // Two-click arm (GUI-flow S6): a whole-inventory
                // irreversible sale never fires on one click.
                holder.lineArm.disarm();
                holder.lineArmMaterial = null;
                if (!holder.sellAllArm.click()) {
                    player.sendMessage(Component.text("Sell EVERYTHING? Every tradeable "
                            + "item you carry will be sold - click 'Sell EVERYTHING' "
                            + "again to confirm, or do anything else to back out.",
                            NamedTextColor.GOLD));
                    render(player, holder);
                    return;
                }
                dispatch(player, "sellall");
                render(player, holder);
            }
            case "toggle" -> {
                holder.sellAllArm.disarm();
                holder.lineArm.disarm();
                holder.lineArmMaterial = null;
                if (holder.view == MarketHolder.View.SELL) {
                    if (module.tradeables().isEmpty()) {
                        player.sendMessage(Component.text(
                                "The buy list could not be read from the market data. "
                                        + "Use /buy <item> <amount> by text for now.",
                                NamedTextColor.RED));
                        return;
                    }
                    holder.view = MarketHolder.View.BUY;
                    holder.page = 0;
                } else {
                    holder.view = MarketHolder.View.SELL;
                    holder.page = 0;
                }
                render(player, holder);
            }
            case "prev" -> {
                holder.sellAllArm.disarm();
                holder.lineArm.disarm();
                holder.lineArmMaterial = null;
                holder.page = Math.max(0, holder.page - 1);
                render(player, holder);
            }
            case "next" -> {
                holder.sellAllArm.disarm();
                holder.lineArm.disarm();
                holder.lineArmMaterial = null;
                int total = holder.view == MarketHolder.View.SELL
                        ? sellLines(player).size() : module.tradeables().size();
                holder.page = MarketMath.clampPage(holder.page + 1, total);
                render(player, holder);
            }
            default -> {
                // Unknown tag: the click was already cancelled; do nothing.
            }
        }
    }

    private void handleSellClick(Player player, MarketHolder holder, ItemStack clicked,
                                 boolean shiftClick) {
        Material material = clicked.getType();
        int total = carriedAmount(player, material);
        if (total <= 0) {
            render(player, holder);
            return;
        }
        holder.sellAllArm.disarm();
        if (shiftClick) {
            // Shift-click sells the whole line - a two-click arm
            // like Sell EVERYTHING's (GUI-flow S6): the first
            // shift-click on a line arms it, the second sells.
            if (!material.name().equals(holder.lineArmMaterial)) {
                holder.lineArmMaterial = material.name();
                holder.lineArm.disarm();
            }
            if (!holder.lineArm.click()) {
                player.sendMessage(Component.text("Sell all " + total + " "
                        + MarketMath.prettyName(material.name()) + "? Shift-click the "
                        + "line again to confirm, or click normally to back out.",
                        NamedTextColor.GOLD));
                render(player, holder);
                return;
            }
            holder.lineArmMaterial = null;
        } else {
            holder.lineArm.disarm();
            holder.lineArmMaterial = null;
        }
        int amount = shiftClick
                ? MarketMath.sellAllAmount(total)
                : MarketMath.sellStackAmount(total, material.getMaxStackSize());
        if (amount > 0) {
            dispatch(player, "sell " + material.name() + " " + amount);
        }
        render(player, holder);
    }

    private void handleBuyClick(Player player, MarketHolder holder, ItemStack clicked,
                                boolean shiftClick) {
        Material material = clicked.getType();
        int amount = MarketMath.buyAmount(shiftClick, material.getMaxStackSize());
        dispatch(player, "buy " + material.name() + " " + amount);
        render(player, holder);
    }

    /**
     * Runs one of DivinityEconomy's own commands as the player. DE does
     * the real work (stock, pricing, permissions, messages); if the
     * command does not exist because DE is gone, the player is told.
     */
    private void dispatch(Player player, String command) {
        if (!player.performCommand(command)) {
            player.sendMessage(Component.text(
                    "That market action is unavailable right now.", NamedTextColor.RED));
        }
    }
}
