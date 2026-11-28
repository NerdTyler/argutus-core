package com.argutus.core;

import com.argutus.core.annals.AnnalsCommands;
import com.argutus.core.annals.AnnalsModule;
import com.argutus.core.blueprint.BlueprintModule;
import com.argutus.core.essentials.EssentialsModule;
import com.argutus.core.feller.FellerModule;
import com.argutus.core.guide.GuideModule;
import com.argutus.core.jobs.JobsModule;
import com.argutus.core.livestock.LivestockModule;
import com.argutus.core.market.MarketModule;
import com.argutus.core.module.CoreModule;
import com.argutus.core.skills.SkillsModule;
import com.argutus.core.storage.PlayerFiles;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * ArgutusCore - the house plugin for the Argutus Gaming server.
 * Phase 1: essentials module. Phase 2: jobs module. Phase 3 (skills)
 * registers as an additional CoreModule behind its own config toggle.
 */
public class ArgutusCore extends JavaPlugin {

    private final List<CoreModule> modules = new ArrayList<>();
    private PlayerFiles playerFiles;
    private BlueprintModule blueprintModule;
    private AnnalsModule annalsModule;

    /** The Annals write API — every plugin records significant events here (append-only). */
    public void annals(String type, String text) { if (annalsModule != null && annalsModule.store() != null) annalsModule.record(type, text); }
    public AnnalsModule annalsModule() { return annalsModule; }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        playerFiles = new PlayerFiles(new File(getDataFolder(), "players"), getLogger());

        if (getCommand("core") != null) {
            CoreCommands coreCommands = new CoreCommands(this);
            getCommand("core").setExecutor(coreCommands);
            getCommand("core").setTabCompleter(coreCommands);
        }

        if (getConfig().getBoolean("modules.essentials.enabled", true)) {
            register(new EssentialsModule(this));
        }
        if (getConfig().getBoolean("modules.jobs.enabled", true)) {
            register(new JobsModule(this));
        }
        // Skills registers after jobs so it can find the live JobsModule,
        // fold its banked overflow, and route future overflow into XP.
        if (getConfig().getBoolean("modules.skills.enabled", true)) {
            register(new SkillsModule(this));
        }
        // Feller registers last so it can find the live JobsModule and
        // SkillsModule and credit every felled log through them.
        if (getConfig().getBoolean("modules.feller.enabled", true)) {
            register(new FellerModule(this));
        }
        // Livestock registers after jobs + skills for the same reason:
        // it credits Farmer money and Farming XP through them and tags
        // provenance on the animals themselves.
        if (getConfig().getBoolean("modules.livestock.enabled", true)) {
            register(new LivestockModule(this));
        }
        // Guide registers last: pure presentation (the new-player book),
        // nothing depends on it. It is gated by its own top-level
        // guide.enabled toggle rather than the modules.* block.
        if (getConfig().getBoolean("guide.enabled", true)) {
            register(new GuideModule(this));
        }
        // Market registers after guide: a pure front end on
        // DivinityEconomy (its commands do the trading), gated by its
        // own top-level market.enabled toggle like the guide's.
        if (getConfig().getBoolean("market.enabled", true)) {
            register(new MarketModule(this));
        }
        // Blueprints registers last: a self-contained service (library,
        // captures, approvals) that other plugins reach through
        // BlueprintHook; /core blueprint routes to it via CoreCommands.
        if (getConfig().getBoolean("blueprints.enabled", true)) {
            blueprintModule = new BlueprintModule(this);
            annalsModule = new AnnalsModule(this);
            register(annalsModule);
            if (getCommand("annals") != null) {
                AnnalsCommands annalsCommands = new AnnalsCommands(this, annalsModule);
                getCommand("annals").setExecutor(annalsCommands);
                getCommand("annals").setTabCompleter(annalsCommands);
            }
            register(blueprintModule);
        }

        getLogger().info("ArgutusCore enabled: " + modules.size() + " module(s) loaded.");
    }

    @Override
    public void onDisable() {
        for (CoreModule module : modules) {
            module.disable();
        }
        modules.clear();
    }

    private void register(CoreModule module) {
        if (module.enable()) {
            modules.add(module);
            getLogger().info(capitalize(module.name()) + " module enabled.");
        } else {
            getLogger().warning(capitalize(module.name()) + " module did NOT enable (see above); "
                    + "the rest of ArgutusCore keeps loading.");
        }
    }

    /** Live modules, in registration order. Used by /core help and reload. */
    public List<CoreModule> modules() {
        return modules;
    }

    /**
     * Shared per-player progression documents (players/<uuid>.yml). The
     * jobs and skills modules each own a section; see PlayerFiles for the
     * load-on-join / save-online-only lifecycle that makes the directory
     * safe to share between servers.
     */
    public PlayerFiles players() {
        return playerFiles;
    }

    /** The blueprint service module, or null when blueprints are disabled. */
    public BlueprintModule blueprintModule() {
        return blueprintModule;
    }

    /** Reloads the main config and every live module's cached values. */
    public void reloadModules() {
        reloadConfig();
        for (CoreModule module : modules) {
            module.reload();
        }
    }

    private String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
