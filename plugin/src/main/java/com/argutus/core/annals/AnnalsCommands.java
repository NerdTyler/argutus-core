package com.argutus.core.annals;

import com.argutus.core.ArgutusCore;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.io.File;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * /annals — text surface + book item + GUI panel (Interface Law: the
 * chronicle also surfaces in /core help). Both read legs answer the
 * SAME query — the latest entries ({@link #LATEST_COUNT} most recent
 * across volumes) — since the 1.7.5 parity fix; the book previously
 * bound only the current volume while chat printed the latest
 * entries, so the two legs showed different slices of the chronicle.
 * The GUI leg ({@code /annals gui}, FA-CORE-2 in 1.7.8) renders that
 * same read query and dispatches the export/correct text commands
 * for its admin actions, so this handler's admin gate is the only
 * gate either leg has.
 */
public final class AnnalsCommands implements CommandExecutor, TabCompleter {

    /** How many of the newest entries both read legs show. */
    static final int LATEST_COUNT = 12;

    private final ArgutusCore plugin;
    private final AnnalsModule module;

    public AnnalsCommands(ArgutusCore plugin, AnnalsModule module) { this.plugin = plugin; this.module = module; }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        AnnalsStore store = module.store();
        if (args.length >= 1 && args[0].equalsIgnoreCase("gui")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            if (module.menus() != null) module.menus().open(p);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("book")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
            BookMeta meta = (BookMeta) book.getItemMeta();
            meta.setTitle("Annals — Latest");
            meta.setAuthor("ArgutusCore");
            java.util.List<String> pages = new java.util.ArrayList<>();
            StringBuilder page = new StringBuilder();
            for (Map<String, Object> e : store.recent(LATEST_COUNT)) {
                String line = "[" + e.get("id") + " · " + e.get("type") + "] " + e.get("text") + "\n";
                if (page.length() + line.length() > 240) { pages.add(page.toString()); page = new StringBuilder(); }
                page.append(line);
            }
            if (page.length() > 0) pages.add(page.toString());
            if (pages.isEmpty()) pages.add("No entries yet.");
            meta.setPages(pages);
            book.setItemMeta(meta);
            p.getInventory().addItem(book);
            sender.sendMessage("§aThe latest entries, bound.");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("export")) {
            if (!sender.hasPermission("argutuscore.admin")) { sender.sendMessage("§cAdmin only."); return true; }
            try {
                File dir = new File(plugin.getDataFolder(), "annals");
                dir.mkdirs();
                File out = new File(dir, "annals-export.json");
                try (FileWriter w = new FileWriter(out)) {
                    w.write("[\n");
                    boolean first = true;
                    for (Map<String, Object> e : store.entries()) {
                        if (!first) w.write(",\n");
                        first = false;
                        w.write("{\"id\":\"" + e.get("id") + "\",\"ts\":" + e.get("ts") + ",\"volume\":\"" + e.get("volume")
                                + "\",\"type\":\"" + e.get("type") + "\",\"text\":\""
                                + String.valueOf(e.get("text")).replace("\\", "\\\\").replace("\"", "\\\"") + "\"}");
                    }
                    w.write("\n]\n");
                }
                sender.sendMessage("§aAnnals exported to " + out.getPath());
            } catch (Exception e) { sender.sendMessage("§cExport failed: " + e.getMessage()); }
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("correct")) {
            if (!sender.hasPermission("argutuscore.admin")) { sender.sendMessage("§cAdmin only — and even admins may only annotate, never rewrite."); return true; }
            // FA-CORE-3 (1.7.8): a short correct call refuses with
            // usage instead of falling through to the read listing,
            // where a mistyped correction looked like a good read.
            if (args.length < 3) { sender.sendMessage("§cUsage: /annals correct <entry-id> <correction text>"); return true; }
            module.correct(args[1], String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length)));
            sender.sendMessage("§aCorrection appended (the original stands).");
            return true;
        }
        sender.sendMessage("§eThe Annals — " + store.size() + " entries, append-only. Latest:");
        for (Map<String, Object> e : store.recent(LATEST_COUNT))
            sender.sendMessage("§7[" + e.get("id") + " · " + e.get("type") + "] §f" + e.get("text"));
        return true;
    }

    /**
     * The completion options for arg 1, prefix- and permission-filtered
     * (the CoreCommands pattern): everyone is offered "book" and "gui";
     * the admin actions "export" and "correct" are offered only to
     * admins, so the completer never advertises a surface the sender
     * cannot use.
     */
    static List<String> completions(boolean admin, String prefix) {
        List<String> options = new ArrayList<>(List.of("book", "gui"));
        if (admin) {
            options.add("export");
            options.add("correct");
        }
        String lower = prefix.toLowerCase();
        options.removeIf(option -> !option.toLowerCase().startsWith(lower));
        return options;
    }

    /**
     * The completion options for {@code correct}'s entry-id argument
     * (FA-CORE-3, 1.7.8): the handler accepts ANY entry id, so admins
     * are offered every id in the store, prefix-filtered. Non-admins
     * are offered none - correct is admin-only, and the completer
     * never advertises a surface the sender cannot use.
     */
    static List<String> entryIdCompletions(boolean admin, List<String> entryIds, String prefix) {
        if (!admin) return List.of();
        String lower = prefix.toLowerCase();
        List<String> options = new ArrayList<>();
        for (String id : entryIds) {
            if (id.toLowerCase().startsWith(lower)) options.add(id);
        }
        return options;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission("argutuscore.admin");
        if (args.length == 1) {
            return completions(admin, args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("correct")) {
            List<String> ids = new ArrayList<>();
            for (Map<String, Object> e : module.store().entries()) {
                ids.add(String.valueOf(e.get("id")));
            }
            return entryIdCompletions(admin, ids, args[1]);
        }
        return List.of();
    }
}
