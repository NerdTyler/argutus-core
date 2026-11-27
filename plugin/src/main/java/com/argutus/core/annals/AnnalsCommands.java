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
import java.util.List;
import java.util.Map;

/** /annals — GUI-free text surface + book item (Interface Law: the chronicle also surfaces in /core help). */
public final class AnnalsCommands implements CommandExecutor, TabCompleter {

    private final ArgutusCore plugin;
    private final AnnalsModule module;

    public AnnalsCommands(ArgutusCore plugin, AnnalsModule module) { this.plugin = plugin; this.module = module; }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        AnnalsStore store = module.store();
        if (args.length >= 1 && args[0].equalsIgnoreCase("book")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            String vol = AnnalsMath.volumeKey(System.currentTimeMillis());
            ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
            BookMeta meta = (BookMeta) book.getItemMeta();
            meta.setTitle("Annals — " + vol);
            meta.setAuthor("ArgutusCore");
            java.util.List<String> pages = new java.util.ArrayList<>();
            StringBuilder page = new StringBuilder();
            for (Map<String, Object> e : store.volume(vol)) {
                String line = "[" + e.get("id") + "] " + e.get("text") + "\n";
                if (page.length() + line.length() > 240) { pages.add(page.toString()); page = new StringBuilder(); }
                page.append(line);
            }
            if (page.length() > 0) pages.add(page.toString());
            if (pages.isEmpty()) pages.add("No entries this volume yet.");
            meta.setPages(pages);
            book.setItemMeta(meta);
            p.getInventory().addItem(book);
            sender.sendMessage("§aThe current volume, bound.");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("export")) {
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
        if (args.length >= 3 && args[0].equalsIgnoreCase("correct")) {
            if (!sender.hasPermission("argutuscore.admin")) { sender.sendMessage("§cAdmin only — and even admins may only annotate, never rewrite."); return true; }
            module.correct(args[1], String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length)));
            sender.sendMessage("§aCorrection appended (the original stands).");
            return true;
        }
        sender.sendMessage("§eThe Annals — " + store.size() + " entries, append-only. Latest:");
        for (Map<String, Object> e : store.recent(12))
            sender.sendMessage("§7[" + e.get("id") + " · " + e.get("type") + "] §f" + e.get("text"));
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? List.of("book", "export", "correct") : List.of();
    }
}
