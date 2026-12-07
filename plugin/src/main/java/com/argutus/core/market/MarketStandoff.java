package com.argutus.core.market;

/**
 * The ArgutusMarket stand-down decision (ArgutusCore 1.7.15).
 *
 * ArgutusMarket is now the server's market: it owns the /market
 * command (a real plugin.yml command in that plugin) and the market
 * hub GUI. ArgutusCore's legacy market module is a chest-GUI front
 * end on DivinityEconomy's market; while ArgutusMarket is installed
 * the two modules would fight over the bare /market name, and Bukkit
 * resolves a contested bare name to whichever plugin registered
 * first - which is how players ended up with Core's "The market is
 * unavailable: DivinityEconomy is not running on this server."
 * refusal while ArgutusMarket's hub never saw the command.
 *
 * So: when ArgutusMarket is present, Core's market module stands
 * down - it registers no /market command of its own and builds no
 * Divinity-backed menus. When ArgutusMarket is absent, behaviour is
 * exactly as before. The decision is a pure function of the presence
 * flag so it is unit-testable without a server; MarketModule feeds
 * it the Bukkit plugin-manager lookup.
 */
public final class MarketStandoff {

    /** The Bukkit plugin name of the standalone market plugin. */
    public static final String PLUGIN_NAME = "ArgutusMarket";

    /** The single INFO line logged at enable when standing down. */
    public static final String STAND_DOWN_MESSAGE =
            "Market module standing down: ArgutusMarket is installed; "
                    + "/market belongs to Argutus Market.";

    private MarketStandoff() {
    }

    /**
     * True when Core's legacy market module must stand down: the
     * ArgutusMarket plugin is installed and enabled on this server.
     */
    public static boolean shouldStandDown(boolean argutusMarketPresent) {
        return argutusMarketPresent;
    }
}
