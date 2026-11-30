package com.argutus.core.annals;

import com.argutus.core.ArgutusCore;
import com.argutus.core.module.CoreModule;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * The Annals (Tyler 2026-11-27): a permanent, append-only world
 * chronicle owned by Core. Every plugin writes significant events
 * through ArgutusCore.annals(type, text). First enable backfills
 * from existing ledgers where they exist (faction foundings from
 * the Factions data folder), marked as backfilled entries.
 */
public final class AnnalsModule implements CoreModule {

    private final ArgutusCore plugin;
    private AnnalsStore store;
    private AnnalsMenus menus;

    public AnnalsModule(ArgutusCore plugin) { this.plugin = plugin; }

    @Override public String name() { return "Annals"; }

    @Override public boolean enable() {
        store = new AnnalsStore(new File(plugin.getDataFolder(), "annals.yml"));
        if (store.size() == 0) backfill();
        // The GUI leg (FA-CORE-2, 1.7.8): the panel whose admin
        // actions dispatch the /annals text commands themselves.
        com.argutus.core.module.ChatPrompt prompt = new com.argutus.core.module.ChatPrompt(plugin);
        menus = new AnnalsMenus(plugin, this, prompt);
        plugin.getServer().getPluginManager().registerEvents(menus, plugin);
        plugin.getServer().getPluginManager().registerEvents(prompt, plugin);
        plugin.getLogger().info("Annals: chronicle open with " + store.size() + " entries.");
        return true;
    }

    @Override public void disable() {}

    @Override public String menuCommand() { return "annals gui"; }

    @Override public List<String> helpLines() {
        return List.of("/annals — read the world chronicle (append-only); /annals gui — the chronicle panel; /annals book — this volume as a book; /annals export — JSON for the wiki");
    }

    public AnnalsStore store() { return store; }

    /** The GUI panel; created on enable. */
    public AnnalsMenus menus() { return menus; }

    public Map<String, Object> record(String type, String text) { return store.append(type, text, "", false); }
    public Map<String, Object> correct(String entryId, String text) { return store.append("CORRECTION", text, entryId, false); }

    /** Seed from the Factions data folder: one backfilled founding entry per faction record found. */
    private void backfill() {
        store.append("CHRONICLE", "The Annals are opened. What follows is the recorded history of this world.", "", true);
        try {
            File factionsDir = new File(plugin.getDataFolder().getParentFile(), "ArgutusFactions");
            int found = 0;
            if (factionsDir.isDirectory()) {
                File[] files = factionsDir.listFiles((d, n) -> n.endsWith(".yml"));
                if (files != null) for (File f : files) {
                    YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
                    for (String key : y.getKeys(false)) {
                        var sec = y.getConfigurationSection(key);
                        if (sec == null) continue;
                        if (sec.contains("name")) {
                            store.append("FOUNDING", "The faction " + sec.getString("name") + " stands in the world (backfilled from faction records).", "", true);
                            found++;
                        }
                        // Factions data nests one level down: factions: <uuid>: {name: ...}
                        for (String sub : sec.getKeys(false)) {
                            var subSec = sec.getConfigurationSection(sub);
                            if (subSec != null && subSec.contains("name")) {
                                store.append("FOUNDING", "The faction " + subSec.getString("name") + " stands in the world (backfilled from faction records).", "", true);
                                found++;
                            }
                        }
                    }
                }
            }
            plugin.getLogger().info("Annals backfill: " + found + " faction founding(s) seeded.");
        } catch (Exception e) {
            plugin.getLogger().warning("Annals backfill skipped: " + e.getMessage());
        }
    }
}
