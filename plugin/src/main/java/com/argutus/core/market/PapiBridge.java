package com.argutus.core.market;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.entity.Player;

import java.util.function.Function;

/**
 * The ONLY class in this plugin that touches PlaceholderAPI's API.
 * PlaceholderAPI is a softdepend: {@link MarketModule} checks the
 * plugin is actually installed and enabled before calling anything
 * here, so this class is never loaded on a server without it. Every
 * other class talks to the resolver function this hands out, which
 * keeps all of the price logic testable without PlaceholderAPI (or a
 * server) on the classpath.
 */
public final class PapiBridge {

    private PapiBridge() {
    }

    /** A placeholder resolver bound to one player, for {@link DePrices}. */
    public static Function<String, String> resolverFor(Player player) {
        return text -> PlaceholderAPI.setPlaceholders(player, text);
    }
}
