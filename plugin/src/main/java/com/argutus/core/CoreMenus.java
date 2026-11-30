package com.argutus.core;

import com.argutus.core.module.CoreModule;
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
 * The /core menu hub: the GUI leg of /core help (interface parity,
 * since 1.7.6). One button per live module, rendered from the same
 * module list /core help aggregates - each button's lore IS the
 * module's helpLines(), and a module with a GUI leg
 * ({@link CoreModule#menuCommand()}) is clickable: the click closes
 * the hub and dispatches the module's own opener command as the
 * player, the performCommand pattern the Essentials GUI uses, so
 * the module's gates and messages are its text leg's by
 * construction. Modules without a GUI (feller, guide) render as
 * plain info tiles carrying their help lines.
 *
 * The hub also carries the GUI leg of /core reload (FA-CORE-2,
 * 1.7.8): an admin-only tile, rendered only for argutuscore.admin
 * holders (the completer's rule), whose click dispatches the text
 * command itself - CoreCommands.reload re-checks the permission
 * at execution, so the gate binds at execution on this leg too.
 *
 * All clicks and drags are cancelled; buttons carry an action id in
 * their persistent data (house pattern).
 */
public final class CoreMenus implements Listener {

    private static final int SIZE = 54;
    private static final int SLOT_RELOAD = 49;
    private static final int SLOT_CLOSE = 53;

    /** The admin permission both /core reload legs gate on. */
    static final String ADMIN_PERMISSION = "argutuscore.admin";

    /**
     * Whether the hub offers the reload tile to a viewer: admins
     * only, mirroring the text completer, which hides "reload"
     * from non-admins (FA-CORE-2, 1.7.8). The execution gate is
     * separate - CoreCommands.reload re-checks the permission when
     * the dispatched command runs.
     */
    public static boolean showsReload(boolean admin) {
        return admin;
    }

    private final ArgutusCore plugin;
    private final NamespacedKey actionKey;

    public CoreMenus(ArgutusCore plugin) {
        this.plugin = plugin;
        this.actionKey = new NamespacedKey(plugin, "core_action");
    }

    /**
     * One hub row: a module's name, its GUI opener command (null
     * when the module has no GUI leg) and its /core help lines.
     * Pure projection of the module list, so the hub's contents are
     * pinnable without a server.
     */
    public record HubEntry(String name, String menuCommand, List<String> helpLines) {
    }

    /** The hub rows for the given live modules, in list order. */
    public static List<HubEntry> entries(List<CoreModule> modules) {
        List<HubEntry> entries = new ArrayList<>();
        for (CoreModule module : modules) {
            entries.add(new HubEntry(module.name(), module.menuCommand(),
                    List.copyOf(module.helpLines())));
        }
        return List.copyOf(entries);
    }

    // ------------------------------------------------------------ opening

    public void open(Player player) {
        CoreHolder holder = new CoreHolder();
        Inventory inventory = Bukkit.createInventory(holder, SIZE,
                Component.text("ArgutusCore"));
        holder.setInventory(inventory);
        render(player, inventory);
        player.openInventory(inventory);
    }

    private void render(Player player, Inventory inventory) {
        inventory.clear();
        int slot = 0;
        for (HubEntry entry : entries(plugin.modules())) {
            if (slot >= SLOT_CLOSE) break;
            List<String> lore = new ArrayList<>(entry.helpLines());
            if (entry.menuCommand() != null) {
                lore.add("Click to open (/" + entry.menuCommand() + ").");
                inventory.setItem(slot++, button(iconFor(entry.name()),
                        "open:" + entry.name(), title(entry.name()), lore));
            } else {
                inventory.setItem(slot++, item(iconFor(entry.name()),
                        title(entry.name()), lore));
            }
        }
        if (showsReload(player.hasPermission(ADMIN_PERMISSION)) && slot <= SLOT_RELOAD) {
            inventory.setItem(SLOT_RELOAD, button(Material.REDSTONE_BLOCK, "reload",
                    "Reload ArgutusCore",
                    List.of("Reload the config and every module's",
                            "cached values - the /core reload command.",
                            "Admin only; the command re-checks your",
                            "permission when it runs.")));
        }
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    private Material iconFor(String moduleName) {
        return switch (moduleName.toLowerCase()) {
            case "essentials" -> Material.RED_BED;
            case "jobs" -> Material.IRON_PICKAXE;
            case "skills" -> Material.EXPERIENCE_BOTTLE;
            case "feller" -> Material.IRON_AXE;
            case "livestock" -> Material.WHEAT;
            case "guide" -> Material.WRITTEN_BOOK;
            case "market" -> Material.EMERALD;
            case "annals" -> Material.BOOK;
            case "blueprints" -> Material.MAP;
            default -> Material.PAPER;
        };
    }

    private String title(String moduleName) {
        return moduleName.isEmpty() ? moduleName
                : Character.toUpperCase(moduleName.charAt(0)) + moduleName.substring(1);
    }

    // --------------------------------------------------------------- clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CoreHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String action = clicked.getItemMeta().getPersistentDataContainer()
                .get(actionKey, PersistentDataType.STRING);
        if (action == null) {
            // A tile with no action id is an information tile (a
            // module with no GUI leg): the click gets feedback
            // instead of silence (GUI-flow S10).
            player.sendMessage(Component.text(
                    "That's an information tile - this module has no menu; "
                            + "its notes are written on the tile.",
                    NamedTextColor.GRAY));
            return;
        }
        if (action.equals("close")) {
            player.closeInventory();
            return;
        }
        if (action.equals("reload")) {
            // The GUI leg of /core reload: dispatch the text command
            // itself, whose handler re-checks argutuscore.admin at
            // execution (FA-CORE-2, 1.7.8).
            player.closeInventory();
            dispatch(player, "core reload");
            return;
        }
        if (action.startsWith("open:")) {
            String name = action.substring("open:".length());
            // Resolve against the live list at click time: the module
            // may have been reloaded since the hub was rendered.
            for (CoreModule module : plugin.modules()) {
                if (module.name().equals(name) && module.menuCommand() != null) {
                    player.closeInventory();
                    dispatch(player, module.menuCommand());
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof CoreHolder) {
            event.setCancelled(true);
        }
    }

    /**
     * Runs the module's own opener command as the player (the
     * MarketMenus/EssentialsMenus pattern): the module command does
     * the real work - same gates, same messages.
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
