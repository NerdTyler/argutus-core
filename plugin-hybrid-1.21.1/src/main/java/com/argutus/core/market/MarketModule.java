package com.argutus.core.market;

import com.argutus.core.ArgutusCore;
import com.argutus.core.module.CoreModule;
import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.List;

/**
 * Market module: a chest-GUI front end on DivinityEconomy's market.
 *
 * DivinityEconomy exposes no Java API for its market (its documented
 * integrations are Vault, which it consumes, and PlaceholderAPI), so
 * this module integrates the way DE itself works: every GUI action
 * dispatches DE's own command as the player (/sell, /buy, /sellall).
 * DE keeps sole ownership of pricing, stock and permissions, and its
 * chat messages confirm each transaction. The GUI therefore never
 * displays an exact price - only that the market sets it at sale time.
 *
 * The one thing read from DE directly is its materials.yml in its data
 * folder, used to know which materials exist in its market (for the
 * Buy catalogue and to filter the Sell view). That read is best-effort:
 * when it yields nothing, the Buy view is omitted and the Sell view
 * shows everything carried, with DE refusing what it does not trade.
 *
 * Since 1.5.1 the GUI also shows DE's live prices when it can: DE
 * publishes them as PlaceholderAPI placeholders, so when
 * PlaceholderAPI is installed (a softdepend) and `market.show-prices`
 * is on, menu renders resolve those placeholders for the viewing
 * player (see {@link DePrices}). Without PlaceholderAPI - or with the
 * toggle off - the GUI behaves exactly as in 1.5.0 and shows no
 * prices, only the honest "set by the market at sale" labels.
 */
public class MarketModule implements CoreModule {

    private final ArgutusCore plugin;

    /** Minimum gap between automatic re-discovery attempts (audit MED-13). */
    static final long REDISCOVERY_INTERVAL_MILLIS = 5_000L;

    private List<String> tradeables = List.of();
    private boolean standingDown;
    private MarketDynamicCommand marketCommand;
    private boolean dePresent;
    private boolean papiPresent;
    private boolean showPrices = true;
    private long lastDiscoverMillis;

    public MarketModule(ArgutusCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "market";
    }

    @Override
    public boolean enable() {
        // ArgutusMarket stand-down (1.7.15): when the standalone
        // market plugin is installed, it owns /market and the market
        // hub. This module then registers no command and builds no
        // Divinity-backed menus - it simply stands down. The lookup
        // is by plugin name through the Bukkit plugin manager;
        // ArgutusMarket is a softdepend so it enables before Core
        // whenever it is installed.
        Plugin argutusMarket = plugin.getServer().getPluginManager()
                .getPlugin(MarketStandoff.PLUGIN_NAME);
        standingDown = MarketStandoff.shouldStandDown(
                argutusMarket != null && argutusMarket.isEnabled());
        if (standingDown) {
            plugin.getLogger().info(MarketStandoff.STAND_DOWN_MESSAGE);
            return true;
        }
        discover();
        MarketMenus menus = new MarketMenus(this, new NamespacedKey(plugin, "market_action"));
        // /market is registered dynamically (see MarketDynamicCommand):
        // a plugin.yml declaration would claim the bare name at load
        // time and could not be stood down when ArgutusMarket is
        // installed. Registered here, after the stand-down check, the
        // absent-case behaviour is unchanged.
        MarketCommands commands = new MarketCommands(menus);
        marketCommand = new MarketDynamicCommand(commands);
        if (!plugin.getServer().getCommandMap().register("market", "argutuscore", marketCommand)) {
            plugin.getLogger().warning("Market module: another plugin already holds /market; "
                    + "Core's market GUI answers to /argutuscore:market instead.");
        }
        plugin.getServer().getPluginManager().registerEvents(menus, plugin);
        if (!dePresent) {
            plugin.getLogger().warning("Market module: DivinityEconomy was not found; "
                    + "/market will tell players the market is unavailable until it is.");
        } else if (tradeables.isEmpty()) {
            plugin.getLogger().warning("Market module: no tradeable materials could be read "
                    + "from DivinityEconomy's data; the Buy view is disabled and the Sell "
                    + "view is unfiltered (DivinityEconomy still refuses untradeable items).");
        } else {
            plugin.getLogger().info("Market module: " + tradeables.size()
                    + " tradeable materials read from DivinityEconomy.");
        }
        if (dePresent) {
            if (pricesEnabled()) {
                plugin.getLogger().info("Market module: live prices via PlaceholderAPI are ON.");
            } else if (showPrices) {
                plugin.getLogger().info("Market module: PlaceholderAPI was not found; "
                        + "the GUI will not show prices (transactions are unaffected).");
            }
        }
        return true;
    }

    @Override
    public void disable() {
        if (marketCommand != null) {
            marketCommand.unregister(plugin.getServer().getCommandMap());
            marketCommand = null;
        }
    }

    /** Whether this module stood down because ArgutusMarket is installed. */
    public boolean standingDown() {
        return standingDown;
    }

    @Override
    public void reload() {
        if (standingDown) {
            return;
        }
        discover();
    }

    @Override
    public String menuCommand() {
        // While standing down the /core hub shows this module as an
        // info tile rather than dispatching a command it no longer owns.
        return standingDown ? null : "market";
    }

    @Override
    public List<String> helpLines() {
        if (standingDown) {
            return List.of(
                    "/market - the market is provided by Argutus Market");
        }
        return List.of(
                "/market - open the market GUI (DivinityEconomy)");
    }

    // -------------------------------------------------------------- accessors

    /** Tradeable material names discovered from DE's data; may be empty. */
    public List<String> tradeables() {
        refreshIfIncomplete();
        return tradeables;
    }

    /** Whether DivinityEconomy is installed and enabled on this server. */
    public boolean dePresent() {
        refreshIfIncomplete();
        return dePresent;
    }

    /**
     * Whether live prices should be shown: the config toggle is on and
     * PlaceholderAPI is installed and enabled. When false the GUI is
     * exactly the 1.5.0 one.
     */
    public boolean pricesEnabled() {
        refreshIfIncomplete();
        return showPrices && papiPresent;
    }

    /**
     * A price service bound to one player for one menu render. When
     * prices are not enabled the service has no resolver and every
     * lookup comes back empty. {@link PapiBridge} is only touched when
     * PlaceholderAPI is present - it is a softdepend.
     */
    public DePrices pricesFor(org.bukkit.entity.Player player) {
        return new DePrices(pricesEnabled() ? PapiBridge.resolverFor(player) : null);
    }

    // -------------------------------------------------------------- discovery

    /**
     * Audit MED-13: discovery is no longer enable-time-only. While the
     * cached state is incomplete (DivinityEconomy absent, no tradeables
     * read, or PlaceholderAPI absent) the accessors re-run discovery -
     * at most once per REDISCOVERY_INTERVAL_MILLIS - so a market whose
     * data becomes ready after Core enables self-heals on the next
     * /market open instead of staying disabled until /core reload.
     * Once the state is complete, discovery never re-runs outside
     * reload().
     */
    private void refreshIfIncomplete() {
        if (standingDown) {
            return;
        }
        boolean complete = dePresent && !tradeables.isEmpty() && papiPresent;
        if (Rediscovery.due(complete, lastDiscoverMillis,
                System.currentTimeMillis(), REDISCOVERY_INTERVAL_MILLIS)) {
            discover();
        }
    }

    private void discover() {
        lastDiscoverMillis = System.currentTimeMillis();
        showPrices = plugin.getConfig().getBoolean("market.show-prices", true);
        Plugin de = plugin.getServer().getPluginManager().getPlugin("DivinityEconomy");
        dePresent = de != null && de.isEnabled();
        Plugin papi = plugin.getServer().getPluginManager().getPlugin("PlaceholderAPI");
        papiPresent = papi != null && papi.isEnabled();
        if (de == null) {
            tradeables = List.of();
            return;
        }
        File folder = de.getDataFolder();
        tradeables = DeMarket.discover(folder);
    }
}
