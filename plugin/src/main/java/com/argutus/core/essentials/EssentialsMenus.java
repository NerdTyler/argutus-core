package com.argutus.core.essentials;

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
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The /essentials menu GUI: a GUI leg for every Essentials function
 * (house GUI + text parity, since 1.7.5) - homes (set/teleport/
 * delete/list), teleport requests (send/accept/deny/cancel), spawn,
 * warps, back, private messages and reply, and the AFK toggle.
 *
 * Views render their state from the same books the commands read
 * (HomeBook, TpaBook, the warps map, AFK set, message partners), and
 * every action dispatches the module's own text command as the player
 * - the MarketMenus pattern - so the rules, gates (the plugin.yml
 * permission nodes are checked by the command dispatch itself) and
 * messages are the text leg's by construction. Free-text inputs (a
 * home name, a message body) are captured from chat via ChatPrompt
 * and likewise handed to the text command.
 *
 * The hub's Admin section (FA-CORE-2, 1.7.8) is the GUI leg of
 * /setspawn, /setwarp and /delwarp: rendered only for
 * argutuscore.admin holders, and every click still dispatches the
 * text command itself, whose plugin.yml permission node
 * (argutuscore.admin) the command dispatch checks at execution -
 * the render is a courtesy, the gate is the dispatch.
 *
 * GUI-flow fix pass (1.7.9): delete mode is a two-click arm - the
 * first click on an entry arms it, the second deletes (S6); the hub
 * re-renders in place when TPA state changes under it (S10); and
 * every view carries a route back to the /core hub (S9).
 *
 * All clicks and drags are cancelled; buttons carry an action id in
 * their persistent data (house pattern).
 */
public final class EssentialsMenus implements Listener {

    private static final int SIZE = 54;
    private static final int PAGE_SIZE = 45;
    private static final int SLOT_PREV = 48;
    private static final int SLOT_BACK = 49;
    private static final int SLOT_NEXT = 50;
    private static final int SLOT_COREHUB = 52;
    private static final int SLOT_CLOSE = 53;

    /** The admin permission the setspawn/setwarp/delwarp commands carry. */
    static final String ADMIN_PERMISSION = "argutuscore.admin";

    private final ArgutusCore plugin;
    private final EssentialsModule module;
    private final ChatPrompt prompt;
    private final NamespacedKey actionKey;

    public EssentialsMenus(ArgutusCore plugin, EssentialsModule module, ChatPrompt prompt) {
        this.plugin = plugin;
        this.module = module;
        this.prompt = prompt;
        this.actionKey = new NamespacedKey(plugin, "essentials_action");
    }

    // ------------------------------------------------------------ opening

    public void open(Player player) {
        EssentialsHolder holder = new EssentialsHolder();
        Inventory inventory = Bukkit.createInventory(holder, SIZE, Component.text("Essentials"));
        holder.setInventory(inventory);
        render(player, holder);
        player.openInventory(inventory);
    }

    private void render(Player player, EssentialsHolder holder) {
        switch (holder.view) {
            case HUB -> renderHub(player, holder);
            case HOMES -> renderHomes(player, holder);
            case WARPS -> renderWarps(player, holder);
            case TPA_PLAYERS, MSG_PLAYERS -> renderPlayers(player, holder);
        }
        // The route back to the /core hub (GUI-flow S9).
        holder.getInventory().setItem(SLOT_COREHUB, button(Material.COMPASS, "corehub",
                "ArgutusCore hub", List.of("Back to the /core menu hub.")));
    }

    /**
     * Re-renders the player's hub if it is currently open on the HUB
     * view (GUI-flow S10): the hub's TPA accept/deny tiles are state
     * rendered at open time, so EssentialsCommands calls this for the
     * other party whenever a request is filed, accepted, denied or
     * cancelled - a request that arrives while the hub is open now
     * appears without a reopen.
     */
    public void refreshHubIfOpen(Player player) {
        if (player.getOpenInventory().getTopInventory().getHolder()
                instanceof EssentialsHolder holder
                && holder.view == EssentialsHolder.View.HUB) {
            render(player, holder);
        }
    }

    private long tpaTimeoutMillis() {
        return plugin.getConfig().getLong("essentials.tpa-timeout-seconds", 60) * 1000L;
    }

    // ---------------------------------------------------------------- hub

    private void renderHub(Player player, EssentialsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        UUID id = player.getUniqueId();
        int homeLimit = plugin.getConfig().getInt("essentials.home-limit", 3);
        List<String> homeNames = module.homes().homeNames(id);

        inventory.setItem(10, button(Material.RED_BED, "homes", "Your homes",
                List.of("You have " + homeNames.size() + " of " + homeLimit + ": "
                                + (homeNames.isEmpty() ? "none yet" : String.join(", ", homeNames)),
                        "Click to open - teleport or delete from there.")));
        inventory.setItem(11, button(Material.LODESTONE, "sethome", "Set a home here",
                List.of("At your current position. You type the name in chat",
                        "('default' for the default name). Limit " + homeLimit + ".")));
        inventory.setItem(12, button(Material.ENDER_PEARL, "warps", "Warps",
                List.of(module.warps().isEmpty()
                        ? "No warps are set."
                        : module.warps().size() + " warp(s): "
                                + String.join(", ", module.warps().keySet()),
                        "Click to open and pick one.")));
        inventory.setItem(13, button(Material.COMPASS, "spawn", "Teleport to spawn", List.of()));
        inventory.setItem(14, button(Material.RECOVERY_COMPASS, "back", "Go back",
                List.of("Return to your previous location (or death point).")));
        inventory.setItem(15, button(Material.PLAYER_HEAD, "tpa-players", "Teleport to a player...",
                List.of("Pick a player; they get the usual accept/deny prompt.")));
        inventory.setItem(16, button(Material.WRITABLE_BOOK, "msg-players", "Message a player...",
                List.of("Pick a player, then type the message in chat.")));

        Optional<TpaBook.Request> incoming = module.tpa()
                .pendingFor(id, System.currentTimeMillis(), tpaTimeoutMillis());
        if (incoming.isPresent()) {
            String from = nameOf(incoming.get().requester());
            inventory.setItem(19, button(Material.EMERALD, "tpaccept",
                    "Accept the request from " + from, List.of("They teleport to you.")));
            inventory.setItem(20, button(Material.RED_DYE, "tpdeny",
                    "Deny the request from " + from, List.of()));
        } else {
            inventory.setItem(19, item(Material.GRAY_DYE, "No incoming teleport request",
                    List.of("Requests expire after "
                            + plugin.getConfig().getInt("essentials.tpa-timeout-seconds", 60) + "s.")));
        }
        Optional<TpaBook.Request> outgoing = module.tpa()
                .outgoing(id, System.currentTimeMillis(), tpaTimeoutMillis());
        if (outgoing.isPresent()) {
            inventory.setItem(21, button(Material.PAPER, "tpacancel",
                    "Cancel your request to " + nameOf(outgoing.get().target()),
                    List.of("Click to cancel the outgoing request.")));
        } else {
            inventory.setItem(21, item(Material.GRAY_DYE, "No outgoing teleport request",
                    List.of()));
        }

        UUID partner = module.msgPartner(id);
        Player partnerPlayer = partner != null ? Bukkit.getPlayer(partner) : null;
        if (partnerPlayer != null) {
            inventory.setItem(23, button(Material.PAPER, "reply",
                    "Reply to " + partnerPlayer.getName(),
                    List.of("Click, then type the reply in chat.")));
        } else {
            inventory.setItem(23, item(Material.GRAY_DYE, "No one to reply to",
                    List.of("Replies go to your last message partner.")));
        }
        boolean afk = module.isAfk(id);
        inventory.setItem(24, button(Material.CLOCK, "afk",
                afk ? "AFK: ON" : "AFK: OFF", List.of("Click to toggle.")));

        // Admin section (FA-CORE-2, 1.7.8): the GUI leg of the
        // three admin management commands. Rendered for admins
        // only; execution is gated by the dispatched commands'
        // own argutuscore.admin plugin.yml node.
        if (player.hasPermission(ADMIN_PERMISSION)) {
            inventory.setItem(28, button(Material.BEACON, "setspawn", "Set spawn here",
                    List.of("Admin: move the server spawn to where",
                            "you stand - the /setspawn command.")));
            inventory.setItem(29, button(Material.FILLED_MAP, "setwarp", "Set a warp here...",
                    List.of("Admin: create or update a warp at your",
                            "position. You type the name in chat -",
                            "the /setwarp command.")));
            inventory.setItem(30, button(Material.REDSTONE, "delwarp-mode", "Delete a warp...",
                    List.of("Admin: open the warp list in delete mode",
                            "and click a warp to delete it - the",
                            "/delwarp command.")));
        }
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    // --------------------------------------------------------------- lists

    private void renderHomes(Player player, EssentialsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        List<String> names = module.homes().homeNames(player.getUniqueId());
        if (names.isEmpty()) {
            inventory.setItem(22, item(Material.GRAY_DYE, "You have no homes yet",
                    List.of("Set one with the hub's 'Set a home here' button.")));
        }
        int start = pageStart(inventory, holder, names.size());
        int slot = 0;
        for (int i = start; i < Math.min(names.size(), start + PAGE_SIZE); i++) {
            String name = names.get(i);
            boolean armed = holder.deleteMode
                    && ("delhome:" + name).equals(holder.deleteArmedFor)
                    && holder.deleteArm.armed();
            inventory.setItem(slot++, button(Material.RED_BED,
                    holder.deleteMode ? "delhome:" + name : "home:" + name, name,
                    List.of(holder.deleteMode
                            ? armed ? "Click AGAIN to DELETE this home - really delete."
                                    : "Click to arm deletion - you will be asked once more."
                            : "Click to teleport home.")));
        }
        inventory.setItem(45, button(Material.REDSTONE, "deletemode",
                holder.deleteMode ? "Delete mode: ON" : "Delete mode: OFF",
                List.of("In delete mode, clicking a home arms its",
                        "deletion; a second click on it deletes.",
                        "Deletion never fires on one click (1.7.9).")));
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "hub", "Back", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    private void renderWarps(Player player, EssentialsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        List<String> names = new ArrayList<>(module.warps().keySet());
        if (names.isEmpty()) {
            inventory.setItem(22, item(Material.GRAY_DYE, "No warps are set", List.of()));
        }
        int start = pageStart(inventory, holder, names.size());
        int slot = 0;
        for (int i = start; i < Math.min(names.size(), start + PAGE_SIZE); i++) {
            String name = names.get(i);
            boolean armed = holder.deleteMode
                    && ("delwarp:" + name).equals(holder.deleteArmedFor)
                    && holder.deleteArm.armed();
            inventory.setItem(slot++, button(Material.ENDER_PEARL,
                    holder.deleteMode ? "delwarp:" + name : "warp:" + name, name,
                    List.of(holder.deleteMode
                            ? armed ? "Click AGAIN to DELETE this warp - really delete (admin)."
                                    : "Click to arm deletion - you will be asked once more (admin)."
                            : "Click to teleport.")));
        }
        // The warp delete-mode toggle is an admin surface (FA-CORE-2):
        // it renders for admins only, and the delwarp command it
        // dispatches is itself gated on argutuscore.admin.
        if (player.hasPermission(ADMIN_PERMISSION)) {
            inventory.setItem(45, button(Material.REDSTONE, "deletemode",
                    holder.deleteMode ? "Delete mode: ON" : "Delete mode: OFF",
                    List.of("In delete mode, clicking a warp arms its",
                            "deletion; a second click on it deletes (admin).",
                            "Deletion never fires on one click (1.7.9).")));
        }
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "hub", "Back", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    private void renderPlayers(Player player, EssentialsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        boolean tpa = holder.view == EssentialsHolder.View.TPA_PLAYERS;
        List<Player> others = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.getUniqueId().equals(player.getUniqueId())) others.add(online);
        }
        if (others.isEmpty()) {
            inventory.setItem(22, item(Material.GRAY_DYE, "No one else is online", List.of()));
        }
        int start = pageStart(inventory, holder, others.size());
        int slot = 0;
        for (int i = start; i < Math.min(others.size(), start + PAGE_SIZE); i++) {
            Player other = others.get(i);
            inventory.setItem(slot++, head(other, (tpa ? "tpa:" : "msg:") + other.getName(),
                    List.of(tpa ? "Click to send a teleport request."
                            : "Click, then type the message in chat.")));
        }
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "hub", "Back", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    /** Renders prev/next + a page tag when needed; returns the page's first index. */
    private int pageStart(Inventory inventory, EssentialsHolder holder, int total) {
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

    private String nameOf(UUID id) {
        Player online = Bukkit.getPlayer(id);
        if (online != null) return online.getName();
        String name = Bukkit.getOfflinePlayer(id).getName();
        return name != null ? name : "Someone";
    }

    // --------------------------------------------------------------- clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof EssentialsHolder holder)) return;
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
        if (event.getInventory().getHolder() instanceof EssentialsHolder) {
            event.setCancelled(true);
        }
    }

    private void handle(Player player, EssentialsHolder holder, String action) {
        // Any action other than clicking the armed entry itself
        // drops the delete arm (GUI-flow S6).
        if (!action.equals(holder.deleteArmedFor)) {
            holder.deleteArm.disarm();
            holder.deleteArmedFor = null;
        }
        switch (action) {
            case "close" -> player.closeInventory();
            case "corehub" -> {
                player.closeInventory();
                dispatch(player, "core menu");
            }
            case "hub" -> {
                holder.view = EssentialsHolder.View.HUB;
                holder.page = 0;
                holder.deleteMode = false;
                render(player, holder);
            }
            case "prev", "next" -> {
                holder.page += action.equals("next") ? 1 : -1;
                if (holder.page < 0) holder.page = 0;
                render(player, holder);
            }
            case "homes" -> {
                holder.view = EssentialsHolder.View.HOMES;
                holder.page = 0;
                render(player, holder);
            }
            case "warps" -> {
                holder.view = EssentialsHolder.View.WARPS;
                holder.page = 0;
                holder.deleteMode = false;
                render(player, holder);
            }
            case "delwarp-mode" -> {
                holder.view = EssentialsHolder.View.WARPS;
                holder.page = 0;
                holder.deleteMode = true;
                render(player, holder);
            }
            case "setspawn" -> {
                player.closeInventory();
                dispatch(player, "setspawn");
            }
            case "setwarp" -> {
                player.closeInventory();
                prompt.ask(player, "Name the warp (1-16 characters: letters, digits, _ or -):",
                        answer -> {
                            if (answer != null) {
                                // The text handler's own refusal, applied
                                // before dispatch: a GUI prompt must not
                                // mint a name the text leg cannot address.
                                String name = Names.normalizeStrict(answer);
                                if (!Names.isValid(name)) {
                                    player.sendMessage(Component.text(
                                            "Warp names are 1-16 characters: letters, digits, _ or -.",
                                            NamedTextColor.RED));
                                } else {
                                    dispatch(player, "setwarp " + name);
                                }
                            }
                            open(player);
                        });
            }
            case "tpa-players" -> {
                holder.view = EssentialsHolder.View.TPA_PLAYERS;
                holder.page = 0;
                render(player, holder);
            }
            case "msg-players" -> {
                holder.view = EssentialsHolder.View.MSG_PLAYERS;
                holder.page = 0;
                render(player, holder);
            }
            case "deletemode" -> {
                holder.deleteMode = !holder.deleteMode;
                render(player, holder);
            }
            case "spawn" -> {
                player.closeInventory();
                dispatch(player, "spawn");
            }
            case "back" -> {
                player.closeInventory();
                dispatch(player, "back");
            }
            case "tpaccept" -> {
                player.closeInventory();
                dispatch(player, "tpaccept");
            }
            case "tpdeny" -> {
                dispatch(player, "tpdeny");
                render(player, holder);
            }
            case "tpacancel" -> {
                dispatch(player, "tpacancel");
                render(player, holder);
            }
            case "afk" -> {
                dispatch(player, "afk");
                render(player, holder);
            }
            case "sethome" -> {
                player.closeInventory();
                prompt.ask(player, "Name the home ('default' for the default name):", answer -> {
                    if (answer != null) {
                        // The text handler's own refusal, applied
                        // before dispatch (1.7.12, audit N1): the
                        // answer must satisfy the Names rule as a
                        // whole - a multi-word answer is refused
                        // with the reason, never silently truncated
                        // to its first token. The setwarp branch
                        // above is the pattern.
                        String command = setHomeCommand(answer);
                        if (command == null) {
                            player.sendMessage(Component.text(
                                    "Home names are 1-16 characters: letters, digits, _ or -.",
                                    NamedTextColor.RED));
                        } else {
                            dispatch(player, command);
                        }
                    }
                    open(player);
                });
            }
            case "reply" -> {
                player.closeInventory();
                prompt.ask(player, "Your reply:", answer -> {
                    if (answer != null) dispatch(player, "r " + answer);
                    open(player);
                });
            }
            default -> {
                if (action.startsWith("home:")) {
                    player.closeInventory();
                    dispatch(player, "home " + action.substring("home:".length()));
                } else if (action.startsWith("delhome:")) {
                    if (armOrDelete(player, holder, action)) {
                        dispatch(player, "delhome " + action.substring("delhome:".length()));
                    }
                    render(player, holder);
                } else if (action.startsWith("warp:")) {
                    player.closeInventory();
                    dispatch(player, "warp " + action.substring("warp:".length()));
                } else if (action.startsWith("delwarp:")) {
                    if (armOrDelete(player, holder, action)) {
                        dispatch(player, "delwarp " + action.substring("delwarp:".length()));
                    }
                    render(player, holder);
                } else if (action.startsWith("tpa:")) {
                    player.closeInventory();
                    dispatch(player, "tpa " + action.substring("tpa:".length()));
                } else if (action.startsWith("msg:")) {
                    String target = action.substring("msg:".length());
                    player.closeInventory();
                    prompt.ask(player, "Message for " + target + ":", answer -> {
                        if (answer != null) dispatch(player, "msg " + target + " " + answer);
                        open(player);
                    });
                }
            }
        }
    }

    /**
     * The delete-mode two-click gate (GUI-flow S6): the first click
     * on an entry arms it and explains; only the second click on the
     * same entry returns true and lets the delete dispatch. Mirrors
     * the confirm step the plugin's sibling flows already had.
     */
    private boolean armOrDelete(Player player, EssentialsHolder holder, String action) {
        if (!action.equals(holder.deleteArmedFor)) {
            holder.deleteArmedFor = action;
            holder.deleteArm.disarm();
        }
        if (holder.deleteArm.click()) {
            holder.deleteArmedFor = null;
            return true;
        }
        player.sendMessage(Component.text("Delete mode: click '"
                + action.substring(action.indexOf(':') + 1)
                + "' once more to DELETE it - this cannot be undone.",
                NamedTextColor.RED));
        return false;
    }

    /**
     * The sethome prompt's decision (1.7.12, audit N1), pure so the
     * flow test can pin it: 'default' (any case, padding ignored)
     * means the bare command, as the prompt text promises; any other
     * answer is normalized and must satisfy the Names rule as a
     * whole. Returns the command to dispatch, or null when the
     * answer is refused (the caller prints the name rule). A null
     * answer (cancelled/expired) also returns null - the caller
     * checks for null first and never reaches the refusal.
     */
    static String setHomeCommand(String answer) {
        if (answer == null) return null;
        String name = Names.normalizeStrict(answer);
        if (name.equals("default")) return "sethome";
        return Names.isValid(name) ? "sethome " + name : null;
    }

    /**
     * Runs the module's own text command as the player (the MarketMenus
     * pattern): EssentialsCommands does the real work - same books,
     * same gates, same messages.
     */
    private void dispatch(Player player, String command) {
        if (!player.performCommand(command)) {
            player.sendMessage(Component.text(
                    "That action is unavailable right now.", NamedTextColor.RED));
        }
    }

    // ---------------------------------------------------------------- items

    private ItemStack head(Player target, String action, List<String> lore) {
        ItemStack item = item(Material.PLAYER_HEAD, target.getName(), lore);
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof SkullMeta skull) {
            skull.setOwningPlayer(target);
            item.setItemMeta(skull);
        }
        ItemMeta tagged = item.getItemMeta();
        tagged.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(tagged);
        return item;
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
}
