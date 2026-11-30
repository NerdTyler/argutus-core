package com.argutus.core.blueprint;

import com.argutus.core.ArgutusCore;
import com.argutus.core.module.CoreModule;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Blueprint module: the server-side blueprint service.
 *
 * Owns the library store (blueprints/library.yml), the stock seed,
 * region captures (two marked corners + optional functional points),
 * export/import files (blueprints/exports and blueprints/imports),
 * blueprint items, and the {@link BlueprintHook} other plugins call.
 * All rules live in the pure classes (BlueprintMath, BlueprintRules,
 * ApprovalBook); this class is only the Bukkit-facing shell.
 *
 * Two player surfaces share this module: the chat commands
 * (BlueprintCommands) and the chest GUI (BlueprintMenus, opened with
 * /core blueprint menu). Both enforce the same sharing gate through
 * {@link #accessibleTo} - since 1.7.5 a blueprint's sharing level is
 * real on every read/mint path, not just in the data model.
 */
public class BlueprintModule implements CoreModule {

    private final ArgutusCore plugin;
    private BlueprintStore store;
    private BlueprintCommands commands;
    private BlueprintMenus menus;
    private boolean active;
    private int maxSize = 32;
    private int maxBlocks = 20000;
    private double royaltyRate = BlueprintMath.DEFAULT_ROYALTY_RATE;

    /** Per-player capture state: two marked corners + pending functional points (absolute). */
    private final Map<UUID, Location> markA = new HashMap<>();
    private final Map<UUID, Location> markB = new HashMap<>();
    private final Map<UUID, Map<String, int[]>> pendingPoints = new HashMap<>();

    public BlueprintModule(ArgutusCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "blueprints";
    }

    @Override
    public boolean enable() {
        readConfig();
        store = new BlueprintStore(new File(plugin.getDataFolder(), "blueprints/library.yml"),
                plugin.getLogger());
        store.load();
        int seeded = 0;
        for (Blueprint stock : StockBlueprints.all()) {
            if (store.byId(stock.id()) == null) {
                store.put(stock);
                seeded++;
            }
        }
        if (seeded > 0) store.save();
        commands = new BlueprintCommands(this);
        com.argutus.core.module.ChatPrompt prompt = new com.argutus.core.module.ChatPrompt(plugin);
        menus = new BlueprintMenus(this, prompt);
        plugin.getServer().getPluginManager().registerEvents(menus, plugin);
        plugin.getServer().getPluginManager().registerEvents(prompt, plugin);
        plugin.getServer().getPluginManager().registerEvents(new BlueprintListener(this), plugin);
        BlueprintHook.register(new BlueprintHook(this));
        active = true;
        plugin.getLogger().info("Blueprints module enabled: " + store.size()
                + " blueprint(s) in the library (" + seeded + " stock seeded), royalty rate "
                + royaltyRate + ", capture cap " + maxSize + "^3 / " + maxBlocks + " blocks.");
        return true;
    }

    @Override
    public void disable() {
        if (store != null) store.save();
        active = false;
    }

    @Override
    public void reload() {
        readConfig();
    }

    @Override
    public String menuCommand() {
        return "core blueprint menu";
    }

    @Override
    public List<String> helpLines() {
        return List.of(
                "/core blueprint menu - open the blueprint GUI (library, capture, sharing, approvals)",
                "/core blueprint list - browse the blueprint library",
                "/core blueprint capture <type> <name> - save the marked region as a blueprint",
                "/core blueprint export <name> - get a share code for a blueprint");
    }

    private void readConfig() {
        maxSize = plugin.getConfig().getInt("blueprints.max-size", 32);
        maxBlocks = plugin.getConfig().getInt("blueprints.max-blocks", 20000);
        royaltyRate = plugin.getConfig().getDouble("blueprints.royalty-rate",
                BlueprintMath.DEFAULT_ROYALTY_RATE);
    }

    // ------------------------------------------------------------ accessors

    public ArgutusCore plugin() {
        return plugin;
    }

    public BlueprintStore store() {
        return store;
    }

    public BlueprintCommands commands() {
        return commands;
    }

    public BlueprintMenus menus() {
        return menus;
    }

    /**
     * The sharing gate every player surface applies (1.7.5 parity fix):
     * may this sender see/use this blueprint at all? Delegates to
     * {@link BlueprintRules#canAccess} with the sender's redeemed set.
     *
     * Conservative defaults, named: PRIVATE means owner-only (plus
     * stock, which is public by definition, and players who redeemed
     * the design's item). FACTION sharing resolves against an EMPTY
     * member set on Core's own surfaces - Core has no faction
     * membership feed, so rather than guess membership (and leak), a
     * faction design is author/redeemed-only here until a membership
     * source exists. NPC-build eligibility (ApprovalBook) is a
     * separate rule and is unchanged. A non-player sender resolves as
     * an anonymous viewer: stock and PUBLIC designs only.
     */
    public boolean accessibleTo(org.bukkit.command.CommandSender sender, Blueprint blueprint) {
        if (sender instanceof Player player) {
            return BlueprintRules.canAccess(player.getUniqueId(), blueprint,
                    java.util.Set.of(), store.redeemedBy(player.getUniqueId()));
        }
        return BlueprintRules.canAccess(null, blueprint, java.util.Set.of(), java.util.Set.of());
    }

    public boolean active() {
        return active;
    }

    public double royaltyRate() {
        return royaltyRate;
    }

    public File blueprintsDir() {
        return new File(plugin.getDataFolder(), "blueprints");
    }

    // ------------------------------------------------------------ capture

    public void mark(Player player, boolean first) {
        (first ? markA : markB).put(player.getUniqueId(), player.getLocation().clone());
    }

    public Location markA(Player player) {
        return markA.get(player.getUniqueId());
    }

    public Location markB(Player player) {
        return markB.get(player.getUniqueId());
    }

    /** Records a functional point at the player's current block, for the next capture. */
    public void markPoint(Player player, String pointName) {
        Location location = player.getLocation();
        pendingPoints.computeIfAbsent(player.getUniqueId(), k -> new LinkedHashMap<>())
                .put(pointName.toLowerCase(),
                        new int[]{location.getBlockX(), location.getBlockY(), location.getBlockZ()});
    }

    public int pendingPointCount(Player player) {
        return pendingPoints.getOrDefault(player.getUniqueId(), Map.of()).size();
    }

    /**
     * Captures the marked region as a blueprint for the player. Returns a
     * player-facing result message (success or the reason it failed).
     * Typed captures that miss their type's required functional points
     * are stored as GENERIC with a note - a capture never fails for that.
     */
    public String capture(Player player, String type, String name) {
        Location a = markA.get(player.getUniqueId());
        Location b = markB.get(player.getUniqueId());
        if (a == null || b == null) {
            return "Mark two corners first: /core blueprint mark a and /core blueprint mark b.";
        }
        if (a.getWorld() == null || !a.getWorld().equals(b.getWorld())) {
            return "Both marks must be in the same world.";
        }
        World world = a.getWorld();
        int minX = Math.min(a.getBlockX(), b.getBlockX());
        int minY = Math.min(a.getBlockY(), b.getBlockY());
        int minZ = Math.min(a.getBlockZ(), b.getBlockZ());
        int maxX = Math.max(a.getBlockX(), b.getBlockX());
        int maxY = Math.max(a.getBlockY(), b.getBlockY());
        int maxZ = Math.max(a.getBlockZ(), b.getBlockZ());
        int sizeX = maxX - minX + 1, sizeY = maxY - minY + 1, sizeZ = maxZ - minZ + 1;
        if (sizeX > maxSize || sizeY > maxSize || sizeZ > maxSize) {
            return "That region is " + sizeX + "x" + sizeY + "x" + sizeZ
                    + "; the capture cap is " + maxSize + " per side.";
        }
        List<String> blocks = new ArrayList<>();
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (block.getType() == Material.AIR
                            || block.getType() == Material.CAVE_AIR
                            || block.getType() == Material.VOID_AIR) continue;
                    blocks.add((x - minX) + "," + (y - minY) + "," + (z - minZ)
                            + "," + block.getType().name());
                    if (blocks.size() > maxBlocks) {
                        return "That region holds more than " + maxBlocks
                                + " blocks; capture something smaller.";
                    }
                }
            }
        }
        if (blocks.isEmpty()) return "That region is all air - nothing to capture.";
        Map<String, String> points = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> point
                : pendingPoints.getOrDefault(player.getUniqueId(), Map.of()).entrySet()) {
            int[] absolute = point.getValue();
            int dx = absolute[0] - minX, dy = absolute[1] - minY, dz = absolute[2] - minZ;
            if (dx < 0 || dy < 0 || dz < 0 || dx >= sizeX || dy >= sizeY || dz >= sizeZ) continue;
            points.put(point.getKey(), dx + "," + dy + "," + dz);
        }
        String id = slug(name) + "-" + UUID.randomUUID().toString().substring(0, 6);
        Blueprint captured = new Blueprint(id, name, player.getName(),
                player.getUniqueId().toString(), type.toUpperCase(), blocks, points,
                Sharing.PRIVATE, null);
        BlueprintRules.Validation validation = BlueprintRules.validateCapture(captured);
        store.put(validation.blueprint());
        store.save();
        pendingPoints.remove(player.getUniqueId());
        String message = "Captured '" + name + "' as " + validation.blueprint().buildingType()
                + " (" + blocks.size() + " blocks, id " + validation.blueprint().id() + ").";
        if (validation.downgraded()) message += " " + validation.note();
        return message;
    }

    static String slug(String name) {
        String slug = name.toLowerCase().replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return slug.isEmpty() ? "blueprint" : slug;
    }

    // ------------------------------------------------------------ export / import

    /** Writes the export file for a blueprint; returns its share code. */
    public String export(Blueprint blueprint) throws IOException {
        File dir = new File(blueprintsDir(), "exports");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("could not create " + dir);
        String code = BlueprintMath.shareCode(blueprint);
        Files.writeString(new File(dir, code + ".json").toPath(),
                BlueprintJson.toJson(blueprint), StandardCharsets.UTF_8);
        return code;
    }

    /**
     * Imports a blueprint file's text. Returns a player-facing result.
     * A broken authorship seal rejects the import outright; a design
     * whose type requirements fail imports as GENERIC with a note.
     * Id collisions (same id, different seal) import under a fresh id.
     */
    public String importJson(String json) {
        BlueprintJson.Parsed parsed;
        try {
            parsed = BlueprintJson.parse(json);
        } catch (IllegalArgumentException e) {
            return "That file is not a valid blueprint: " + e.getMessage();
        }
        if (!parsed.sealIntact()) {
            return "Import rejected: the authorship seal is broken "
                    + "(the file's contents do not match its checksum).";
        }
        Blueprint incoming = parsed.blueprint();
        Blueprint existing = store.byId(incoming.id());
        if (existing != null && existing.checksum().equals(incoming.checksum())) {
            return "'" + incoming.name() + "' is already in the library with the same seal.";
        }
        if (existing != null) {
            incoming = new Blueprint(
                    incoming.id() + "-" + BlueprintMath.shareCode(incoming).toLowerCase(),
                    incoming.name(), incoming.authorName(), incoming.authorUuid(),
                    incoming.buildingType(), incoming.blockMap(), incoming.functionalPoints(),
                    incoming.sharing(), incoming.note());
        }
        BlueprintRules.Validation validation = BlueprintRules.validateCapture(incoming);
        store.put(validation.blueprint());
        store.save();
        String message = "Imported '" + validation.blueprint().name() + "' by "
                + validation.blueprint().authorName() + " as "
                + validation.blueprint().buildingType() + " (id "
                + validation.blueprint().id() + ").";
        if (validation.downgraded()) message += " " + validation.note();
        return message;
    }

    // ------------------------------------------------------------ items

    /** The PAPER blueprint item for a design, its id carried in the lore. */
    public ItemStack blueprintItem(Blueprint blueprint) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("Blueprint: " + blueprint.name(), NamedTextColor.AQUA));
            meta.setLore(List.of(
                    "blueprint-id: " + blueprint.id(),
                    "Author: " + blueprint.authorName(),
                    "Type: " + blueprint.buildingType(),
                    "Right-click to add this blueprint to your library."));
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Extracts a blueprint id from an item's lore; null when it is not a blueprint item. */
    public static String blueprintIdOf(ItemStack item) {
        if (item == null || item.getType() != Material.PAPER || !item.hasItemMeta()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore() || meta.getLore() == null) return null;
        for (String line : meta.getLore()) {
            if (line != null && line.startsWith("blueprint-id: ")) {
                return line.substring("blueprint-id: ".length()).trim();
            }
        }
        return null;
    }

    /**
     * Redeems a blueprint item for a player: adds the design to their
     * redeemed set (their personal library access). Idempotent.
     * Returns a player-facing message, or null for an unknown blueprint.
     */
    public String redeem(Player player, String blueprintId) {
        Blueprint blueprint = store.byId(blueprintId);
        if (blueprint == null) return null;
        boolean added = store.redeem(player.getUniqueId(), blueprintId);
        store.save();
        return added
                ? "Blueprint '" + blueprint.name() + "' added to your library."
                : "Blueprint '" + blueprint.name() + "' is already in your library.";
    }
}
