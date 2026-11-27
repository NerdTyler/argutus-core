package com.argutus.core.guide;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Join gift: on a join, a player who has not yet received their one
 * tracked copy of the guide book is handed it and recorded (see
 * GuideModule.giveJoinGift). New players and existing players are
 * treated exactly the same - the recipients record, not play history,
 * decides.
 */
public class GuideListener implements Listener {

    private final GuideModule module;

    public GuideListener(GuideModule module) {
        this.module = module;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (module.giveOnFirstJoin()) {
            module.giveJoinGift(event.getPlayer());
        }
    }
}
