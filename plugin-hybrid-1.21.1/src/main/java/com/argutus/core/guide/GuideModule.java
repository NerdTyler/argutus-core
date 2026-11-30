package com.argutus.core.guide;

import com.argutus.core.ArgutusCore;
import com.argutus.core.module.CoreModule;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * Guide module: the new-player guide as an in-game written book.
 * Every player receives exactly one copy on a join until they have
 * theirs (guide.give-on-first-join), tracked persistently in
 * guide-recipients.txt in the plugin data folder, and anyone can pull a
 * fresh copy any time with /guide (which never touches the record).
 *
 * The text is live-editable: on enable, the bundled guide-pages.txt is
 * copied into the plugin data folder when no copy exists there, and the
 * pages are ALWAYS loaded from that data-folder file, so editing it and
 * running /core reload (or restarting) updates the book with no rebuild.
 * When the data-folder file is missing, unreadable, or yields no pages,
 * the module falls back to the bundled resource.
 */
public class GuideModule implements CoreModule {

    private final ArgutusCore plugin;

    private List<String> pages = List.of();
    private boolean giveOnFirstJoin = true;
    private GuideRecipients recipients = new GuideRecipients();

    public GuideModule(ArgutusCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "guide";
    }

    @Override
    public boolean enable() {
        readConfig();
        recipients = loadRecipients();
        pages = loadPages();
        if (pages.isEmpty()) {
            plugin.getLogger().warning("Guide module: no guide pages could be loaded "
                    + "(data folder or bundled); module disabled.");
            return false;
        }
        for (String problem : GuideBook.problems(pages)) {
            plugin.getLogger().warning("Guide module: " + problem + ".");
        }

        GuideCommands commands = new GuideCommands(this);
        if (plugin.getCommand("guide") != null) {
            plugin.getCommand("guide").setExecutor(commands);
            plugin.getCommand("guide").setTabCompleter(commands);
        }
        plugin.getServer().getPluginManager().registerEvents(new GuideListener(this), plugin);

        plugin.getLogger().info("Guide module enabled: " + pages.size()
                + " page(s), join gift " + (giveOnFirstJoin ? "on" : "off")
                + ", " + recipients.size() + " player(s) already have their copy.");
        return true;
    }

    @Override
    public void disable() {
    }

    @Override
    public void reload() {
        readConfig();
        List<String> reloaded = loadPages();
        if (!reloaded.isEmpty()) {
            pages = reloaded;
        }
        // Deliberately NOT touching the recipients record: a reload must
        // never hand everyone a second "one-time" copy.
    }

    @Override
    public List<String> helpLines() {
        return List.of(
                "/guide - get a copy of the new player guide book");
    }

    // -------------------------------------------------------------- config

    private void readConfig() {
        giveOnFirstJoin = plugin.getConfig().getBoolean("guide.give-on-first-join", true);
    }

    // -------------------------------------------------------------- accessors

    public boolean giveOnFirstJoin() {
        return giveOnFirstJoin;
    }

    public List<String> pages() {
        return pages;
    }

    // -------------------------------------------------------------- the book

    /**
     * The join gift: hands the player their one tracked copy, unless they
     * already have it. The handout is recorded (and the recipients file
     * saved) in the same moment, so nobody is gifted twice and nobody
     * recorded is skipped. Returns true when a book was handed out.
     */
    public boolean giveJoinGift(Player player) {
        if (!recipients.add(player.getUniqueId())) return false;
        saveRecipients();
        giveBook(player);
        return true;
    }

    /** Hands the player one guide book; a full inventory drops it at their feet. */
    public void giveBook(Player player) {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        if (meta != null) {
            meta.setTitle(GuideBook.TITLE);
            meta.setAuthor(GuideBook.AUTHOR);
            meta.setPages(pages);
            book.setItemMeta(meta);
        }
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(book);
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }

    // -------------------------------------------------------------- loading

    private File recipientsFile() {
        return new File(plugin.getDataFolder(), "guide-recipients.txt");
    }

    /**
     * Loads the recipients record from the data folder. A missing file
     * simply starts empty - everyone gets their one copy. An unreadable
     * file also starts empty (with a warning): the worst case is a
     * player receiving a second book, never a lost record silently
     * treated as authoritative.
     */
    private GuideRecipients loadRecipients() {
        try {
            return GuideRecipients.load(recipientsFile().toPath());
        } catch (IOException e) {
            plugin.getLogger().warning("Guide module: could not read guide-recipients.txt ("
                    + e.getMessage() + "); starting with an empty record.");
            return new GuideRecipients();
        }
    }

    private void saveRecipients() {
        try {
            recipients.save(recipientsFile().toPath());
        } catch (IOException e) {
            plugin.getLogger().warning("Guide module: could not save guide-recipients.txt: "
                    + e.getMessage());
        }
    }

    /**
     * Loads the pages from the data-folder guide-pages.txt (saving the
     * bundled copy there first when none exists), falling back to the
     * bundled resource when the file cannot supply any pages.
     */
    private List<String> loadPages() {
        File file = new File(plugin.getDataFolder(), "guide-pages.txt");
        if (!file.exists()) {
            // First run: drop the bundled text into the data folder so the
            // server owner can edit it live.
            try {
                plugin.saveResource("guide-pages.txt", false);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Guide module: bundled guide-pages.txt missing: "
                        + e.getMessage());
            }
        }
        if (file.exists()) {
            try {
                List<String> fromFile = GuideBook.parsePages(
                        Files.readString(file.toPath(), StandardCharsets.UTF_8));
                if (!fromFile.isEmpty()) return fromFile;
                plugin.getLogger().warning("Guide module: data-folder guide-pages.txt has no "
                        + "pages; using the bundled text.");
            } catch (IOException e) {
                plugin.getLogger().warning("Guide module: could not read data-folder "
                        + "guide-pages.txt (" + e.getMessage() + "); using the bundled text.");
            }
        }
        try (InputStream in = plugin.getResource("guide-pages.txt")) {
            if (in != null) {
                return GuideBook.parsePages(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Guide module: could not read bundled guide-pages.txt: "
                    + e.getMessage());
        }
        return List.of();
    }
}
