package com.argutus.core.blueprint;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * /core blueprint ... - the blueprint service's chat surface.
 *
 *   mark a|b                          mark a capture corner at your feet
 *   point <name>                      mark a functional point for the next capture
 *   capture <type> <name>             save the marked region as a blueprint
 *   list                              browse the library
 *   info <name>                       one blueprint in detail
 *   share <name> <private|faction|public>
 *   approve <faction> <name> [once|library]   (argutuscore.blueprint.approve)
 *   category <faction> <type> <on|off>        (argutuscore.blueprint.approve)
 *   revoke <faction> <name>                   (argutuscore.blueprint.approve)
 *   export <name>                     write the export file, get its share code
 *   import <code>                     import from blueprints/exports/<code>.json
 *   importfile <filename>             import a file dropped in blueprints/imports/
 *   item <name>                       receive the blueprint as a redeemable item
 *   menu                              open the blueprint GUI (every subcommand above)
 *
 * The GUI leg is BlueprintMenus (house GUI + text parity); both
 * surfaces enforce the same gates: list/info/export/item resolve only
 * designs the sender may access (BlueprintModule.accessibleTo - a
 * design the sender cannot access reads exactly like one that does
 * not exist), and the approval subcommands require the permission
 * node, which stands in for the faction role gate, whose pure
 * predicate is ApprovalBook.canApprove for API callers.
 */
public class BlueprintCommands {

    private final BlueprintModule module;

    public BlueprintCommands(BlueprintModule module) {
        this.module = module;
    }

    public boolean onCommand(CommandSender sender, String[] args) {
        if (args.length == 0) return usage(sender);
        return switch (args[0].toLowerCase()) {
            case "mark" -> mark(sender, args);
            case "point" -> point(sender, args);
            case "capture" -> capture(sender, args);
            case "list" -> list(sender);
            case "info" -> info(sender, args);
            case "share" -> share(sender, args);
            case "approve" -> approve(sender, args);
            case "category" -> category(sender, args);
            case "revoke" -> revoke(sender, args);
            case "export" -> export(sender, args);
            case "import" -> importByCode(sender, args);
            case "importfile" -> importFile(sender, args);
            case "item" -> item(sender, args);
            case "menu", "gui" -> menu(sender);
            default -> usage(sender);
        };
    }

    private boolean menu(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        module.menus().open(player);
        return true;
    }

    // ---------------------------------------------------------- completion

    /** The data the completion logic draws on, gathered live per call. */
    record CompletionData(List<String> blueprintIds, List<String> approvableIds,
                          List<String> factions,
                          List<String> types, List<String> points,
                          List<String> importFiles, List<String> exportCodes,
                          Map<String, List<String>> approvalsByFaction) {
    }

    public List<String> tabComplete(CommandSender sender, String[] args) {
        List<String> ids = module.store().all().stream()
                .filter(blueprint -> module.accessibleTo(sender, blueprint))
                .map(Blueprint::id).toList();
        // The approve/revoke handlers resolve ANY design by name (their
        // gate is the approve permission, not read access - the same
        // reach the GUI approve picker has over store().all()), so
        // their completion draws on the unfiltered set. Read positions
        // keep the accessible set above; privacy is untouched there.
        List<String> approvableIds = module.store().all().stream()
                .map(Blueprint::id).toList();
        java.util.Set<String> factions = new java.util.TreeSet<>();
        factions.addAll(module.store().approvals().approvals().keySet());
        factions.addAll(module.store().approvals().categoryPolicies().keySet());
        java.util.Set<String> types = new java.util.TreeSet<>(BlueprintRules.REQUIRED_POINTS.keySet());
        types.add("GENERIC");
        java.util.Set<String> points = new java.util.TreeSet<>();
        for (java.util.Set<String> required : BlueprintRules.REQUIRED_POINTS.values()) points.addAll(required);
        for (Blueprint blueprint : module.store().all()) {
            types.add(blueprint.buildingType());
            points.addAll(blueprint.functionalPoints().keySet());
        }
        Map<String, List<String>> approvalsByFaction = new java.util.TreeMap<>();
        module.store().approvals().approvals().forEach((faction, byBlueprint) ->
                approvalsByFaction.put(faction, List.copyOf(byBlueprint.keySet())));
        return complete(new CompletionData(ids, approvableIds, List.copyOf(factions),
                List.copyOf(types), List.copyOf(points), directoryNames("imports", true),
                directoryNames("exports", false), approvalsByFaction), args);
    }

    /** File names in blueprints/&lt;sub&gt; ending .json; codes are names with the suffix cut. */
    private List<String> directoryNames(String sub, boolean keepSuffix) {
        File[] files = new File(module.blueprintsDir(), sub)
                .listFiles((dir, name) -> name.toLowerCase().endsWith(".json"));
        if (files == null) return List.of();
        List<String> names = new java.util.ArrayList<>();
        for (File file : files) {
            String name = file.getName();
            names.add(keepSuffix ? name : name.substring(0, name.length() - ".json".length()));
        }
        names.sort(String::compareTo);
        return names;
    }

    /**
     * Pure completion logic (unit-tested): every argument position of
     * every subcommand offers its real candidates. Read positions
     * (info/share/export/item) offer the sender-accessible set only,
     * so completion never leaks the name of a design the sender could
     * not open; the approve position and the revoke fallback offer
     * the full set instead, because those handlers resolve any design
     * by name behind the approve permission - the same reach the GUI
     * approve picker has - so completion mirrors the handler's reach,
     * never the caller's read access.
     */
    static List<String> complete(CompletionData data, String[] args) {
        if (args.length == 0) return List.of();
        String sub = args[0].toLowerCase();
        if (args.length == 1) {
            return filter(List.of("mark", "point", "capture", "list", "info", "share",
                    "approve", "category", "revoke", "export", "import", "importfile",
                    "item", "menu"), args[0]);
        }
        String prefix = args[args.length - 1];
        if (args.length == 2) {
            return filter(switch (sub) {
                case "mark" -> List.of("a", "b");
                case "point" -> data.points();
                case "capture" -> data.types();
                case "info", "share", "export", "item" -> data.blueprintIds();
                case "approve", "category", "revoke" -> data.factions();
                case "import" -> data.exportCodes();
                case "importfile" -> data.importFiles();
                default -> List.of();
            }, prefix);
        }
        if (args.length == 3) {
            return filter(switch (sub) {
                case "share" -> List.of("private", "faction", "public");
                case "approve" -> data.approvableIds();
                case "category" -> data.types();
                case "revoke" -> data.approvalsByFaction()
                        .getOrDefault(args[1], data.approvableIds());
                default -> List.of();
            }, prefix);
        }
        if (args.length == 4) {
            return filter(switch (sub) {
                case "approve" -> List.of("once", "library");
                case "category" -> List.of("on", "off");
                default -> List.of();
            }, prefix);
        }
        return List.of();
    }

    // ------------------------------------------------------------ capture

    private boolean mark(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        if (args.length < 2 || !(args[1].equalsIgnoreCase("a") || args[1].equalsIgnoreCase("b"))) {
            return say(sender, "Usage: /core blueprint mark a|b", NamedTextColor.RED);
        }
        boolean first = args[1].equalsIgnoreCase("a");
        module.mark(player, first);
        return say(sender, "Corner " + (first ? "A" : "B") + " marked at your position.",
                NamedTextColor.GREEN);
    }

    private boolean point(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        if (args.length < 2) {
            return say(sender, "Usage: /core blueprint point <name> (e.g. cells, classroom, altar)",
                    NamedTextColor.RED);
        }
        module.markPoint(player, args[1]);
        return say(sender, "Functional point '" + args[1].toLowerCase() + "' marked here; "
                + "it will be saved with your next capture.", NamedTextColor.GREEN);
    }

    private boolean capture(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        if (args.length < 3) {
            return say(sender, "Usage: /core blueprint capture <type> <name> "
                    + "(types: GENERIC, SCHOOL, PRISON, JAIL, TEMPLE, ...)", NamedTextColor.RED);
        }
        String result = module.capture(player, args[1], args[2]);
        boolean ok = result.startsWith("Captured");
        return say(sender, result, ok ? NamedTextColor.GREEN : NamedTextColor.RED);
    }

    // ------------------------------------------------------------ library

    private boolean list(CommandSender sender) {
        // Sharing gate (1.7.5): the list shows only designs the sender
        // may access - the same set the GUI library and tab completion
        // offer. A design the sender cannot access is invisible here.
        List<Blueprint> all = module.store().all().stream()
                .filter(blueprint -> module.accessibleTo(sender, blueprint)).toList();
        if (all.isEmpty()) return say(sender, "The blueprint library is empty.", NamedTextColor.GRAY);
        say(sender, "Blueprint library (" + all.size() + "):", NamedTextColor.GOLD);
        for (Blueprint blueprint : all) {
            say(sender, "  " + blueprint.id() + " - " + blueprint.name()
                    + " [" + blueprint.buildingType() + "] by " + blueprint.authorName()
                    + ", " + blueprint.sharing() + ", " + blueprint.blockMap().size() + " blocks",
                    NamedTextColor.GRAY);
        }
        return true;
    }

    private boolean info(CommandSender sender, String[] args) {
        Blueprint blueprint = lookup(sender, args);
        if (blueprint == null) return true;
        int[] footprint = blueprint.footprint();
        say(sender, blueprint.name() + " (" + blueprint.id() + ")", NamedTextColor.GOLD);
        say(sender, "  Type: " + blueprint.buildingType() + "   Sharing: " + blueprint.sharing()
                + "   Author: " + blueprint.authorName(), NamedTextColor.GRAY);
        say(sender, "  Footprint: " + footprint[0] + " x " + footprint[1] + " x " + footprint[2]
                + "   Blocks: " + blueprint.blockMap().size(), NamedTextColor.GRAY);
        say(sender, "  Palette: " + String.join(", ", blueprint.palette()), NamedTextColor.GRAY);
        StringBuilder bill = new StringBuilder();
        for (Map.Entry<String, Integer> entry : blueprint.billOfMaterials().entrySet()) {
            if (bill.length() > 0) bill.append(", ");
            bill.append(entry.getKey()).append(" x").append(entry.getValue());
        }
        say(sender, "  Bill: " + bill, NamedTextColor.GRAY);
        if (!blueprint.functionalPoints().isEmpty()) {
            say(sender, "  Points: " + blueprint.functionalPoints(), NamedTextColor.GRAY);
        }
        if (blueprint.note() != null) {
            say(sender, "  Note: " + blueprint.note(), NamedTextColor.YELLOW);
        }
        say(sender, "  Checksum: " + blueprint.checksum(), NamedTextColor.DARK_GRAY);
        return true;
    }

    private boolean share(CommandSender sender, String[] args) {
        if (args.length < 3) {
            return say(sender, "Usage: /core blueprint share <name> <private|faction|public>",
                    NamedTextColor.RED);
        }
        Blueprint blueprint = lookup(sender, args);
        if (blueprint == null) return true;
        Sharing sharing = Sharing.parse(args[2]);
        if (sharing == null) {
            return say(sender, "Sharing must be private, faction or public.", NamedTextColor.RED);
        }
        if (sender instanceof Player player && !blueprint.isStock()
                && !player.getUniqueId().toString().equals(blueprint.authorUuid())
                && !sender.hasPermission("argutuscore.admin")) {
            return say(sender, "Only the author can change a blueprint's sharing.",
                    NamedTextColor.RED);
        }
        blueprint.setSharing(sharing);
        module.store().save();
        return say(sender, "'" + blueprint.name() + "' is now shared as " + sharing + ".",
                NamedTextColor.GREEN);
    }

    // ------------------------------------------------------------ approvals

    private boolean approve(CommandSender sender, String[] args) {
        if (!requireApprover(sender)) return true;
        if (args.length < 3) {
            return say(sender, "Usage: /core blueprint approve <faction> <name> [once|library]",
                    NamedTextColor.RED);
        }
        Blueprint blueprint = module.store().find(args[2]);
        if (blueprint == null) {
            return say(sender, "No blueprint named '" + args[2] + "'.", NamedTextColor.RED);
        }
        String scopeText = args.length >= 4 ? args[3] : "library";
        ApprovalBook.Scope scope = switch (scopeText.toLowerCase()) {
            case "once" -> ApprovalBook.Scope.ONE_BUILD;
            case "library" -> ApprovalBook.Scope.LIBRARY;
            default -> null;
        };
        if (scope == null) {
            return say(sender, "Scope must be 'once' or 'library'.", NamedTextColor.RED);
        }
        module.store().approvals().recordApproval(new ApprovalBook.Approval(
                args[1], blueprint.id(), scope, sender.getName(),
                System.currentTimeMillis(), blueprint.checksum()));
        module.store().save();
        return say(sender, "Approved '" + blueprint.name() + "' for faction " + args[1]
                + " (" + scope + ", seal " + blueprint.checksum().substring(0, 8) + "...). "
                + "If the design changes, this approval goes stale and must be renewed.",
                NamedTextColor.GREEN);
    }

    private boolean category(CommandSender sender, String[] args) {
        if (!requireApprover(sender)) return true;
        if (args.length < 4) {
            return say(sender, "Usage: /core blueprint category <faction> <type> <on|off>",
                    NamedTextColor.RED);
        }
        boolean on = args[3].equalsIgnoreCase("on");
        if (!on && !args[3].equalsIgnoreCase("off")) {
            return say(sender, "Category policy must be 'on' or 'off'.", NamedTextColor.RED);
        }
        module.store().approvals().setCategoryPolicy(args[1], args[2], on);
        module.store().save();
        return say(sender, "Faction " + args[1] + ": category " + args[2].toUpperCase()
                + " is now " + (on ? "ON (pre-approved)" : "OFF (vetoed)") + ".",
                NamedTextColor.GREEN);
    }

    private boolean revoke(CommandSender sender, String[] args) {
        if (!requireApprover(sender)) return true;
        if (args.length < 3) {
            return say(sender, "Usage: /core blueprint revoke <faction> <name>", NamedTextColor.RED);
        }
        Blueprint blueprint = module.store().find(args[2]);
        if (blueprint == null) {
            return say(sender, "No blueprint named '" + args[2] + "'.", NamedTextColor.RED);
        }
        boolean removed = module.store().approvals().revoke(args[1], blueprint.id());
        module.store().save();
        return say(sender, removed
                        ? "Approval of '" + blueprint.name() + "' for faction " + args[1]
                        + " revoked; future NPC builds lose eligibility (builds in progress are unaffected)."
                        : "Faction " + args[1] + " had no approval of '" + blueprint.name() + "' to revoke.",
                removed ? NamedTextColor.GREEN : NamedTextColor.GRAY);
    }

    private boolean requireApprover(CommandSender sender) {
        if (sender.hasPermission("argutuscore.blueprint.approve")) return true;
        say(sender, "You do not have permission to manage blueprint approvals "
                + "(faction leaders, regents and build-authority roles do).", NamedTextColor.RED);
        return false;
    }

    // ------------------------------------------------------------ export / import

    private boolean export(CommandSender sender, String[] args) {
        Blueprint blueprint = lookup(sender, args);
        if (blueprint == null) return true;
        try {
            String code = module.export(blueprint);
            return say(sender, "Exported '" + blueprint.name() + "'. Share code: " + code
                    + " (file blueprints/exports/" + code + ".json). "
                    + "Anyone with the file can /core blueprint import " + code + " on this server, "
                    + "or drop it in blueprints/imports/ elsewhere.", NamedTextColor.GREEN);
        } catch (IOException e) {
            return say(sender, "Export failed: " + e.getMessage(), NamedTextColor.RED);
        }
    }

    private boolean importByCode(CommandSender sender, String[] args) {
        if (args.length < 2) {
            return say(sender, "Usage: /core blueprint import <code>", NamedTextColor.RED);
        }
        String code = args[1].replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        File file = new File(new File(module.blueprintsDir(), "exports"), code + ".json");
        return importFromFile(sender, file, "share code " + code);
    }

    private boolean importFile(CommandSender sender, String[] args) {
        if (args.length < 2) {
            return say(sender, "Usage: /core blueprint importfile <filename> "
                    + "(a file in blueprints/imports/)", NamedTextColor.RED);
        }
        String filename = args[1];
        if (filename.contains("/") || filename.contains("\\") || filename.contains("..")) {
            return say(sender, "Filename only - no paths.", NamedTextColor.RED);
        }
        File file = new File(new File(module.blueprintsDir(), "imports"), filename);
        return importFromFile(sender, file, "file " + filename);
    }

    private boolean importFromFile(CommandSender sender, File file, String what) {
        if (!file.exists()) {
            return say(sender, "No blueprint found for " + what + " (" + file.getPath() + ").",
                    NamedTextColor.RED);
        }
        try {
            String result = module.importJson(Files.readString(file.toPath(), StandardCharsets.UTF_8));
            boolean ok = result.startsWith("Imported") || result.contains("already in the library");
            return say(sender, result, ok ? NamedTextColor.GREEN : NamedTextColor.RED);
        } catch (IOException e) {
            return say(sender, "Import failed: " + e.getMessage(), NamedTextColor.RED);
        }
    }

    // ------------------------------------------------------------ items

    private boolean item(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) return true;
        Blueprint blueprint = lookup(sender, args);
        if (blueprint == null) return true;
        player.getInventory().addItem(module.blueprintItem(blueprint)).values()
                .forEach(leftover -> player.getWorld()
                        .dropItemNaturally(player.getLocation(), leftover));
        return say(sender, "Here is the blueprint item for '" + blueprint.name()
                + "'. Anyone who right-clicks it adds the design to their library.",
                NamedTextColor.GREEN);
    }

    // ------------------------------------------------------------ helpers

    private Blueprint lookup(CommandSender sender, String[] args) {
        if (args.length < 2) {
            say(sender, "Usage: /core blueprint " + args[0].toLowerCase() + " <name>",
                    NamedTextColor.RED);
            return null;
        }
        Blueprint blueprint = module.store().find(args[1]);
        // Sharing gate (1.7.5): an inaccessible design answers exactly
        // like a missing one - info/export/item never confirm that a
        // PRIVATE design exists, let alone hand out its block map.
        if (blueprint == null || !module.accessibleTo(sender, blueprint)) {
            say(sender, "No blueprint named '" + args[1] + "'. Try /core blueprint list.",
                    NamedTextColor.RED);
            return null;
        }
        return blueprint;
    }

    private Player requirePlayer(CommandSender sender) {
        if (sender instanceof Player player) return player;
        sender.sendMessage(Component.text("That command is for players only.", NamedTextColor.RED));
        return null;
    }

    private boolean usage(CommandSender sender) {
        say(sender, "Blueprint commands:", NamedTextColor.GOLD);
        for (String line : List.of(
                "menu - open the blueprint GUI (every command below has a button there)",
                "mark a|b - mark capture corners; point <name> - mark a functional point",
                "capture <type> <name> - save the marked region",
                "list / info <name> / share <name> <private|faction|public>",
                "approve <faction> <name> [once|library] / category <faction> <type> <on|off> / revoke <faction> <name>",
                "export <name> / import <code> / importfile <filename> / item <name>")) {
            say(sender, "  " + line, NamedTextColor.GRAY);
        }
        return true;
    }

    private boolean say(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
        return true;
    }

    private static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase();
        return options.stream().filter(option -> option.toLowerCase().startsWith(lower)).toList();
    }
}
