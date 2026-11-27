package com.argutus.core.blueprint;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

/**
 * Blueprint items: right-clicking a PAPER item carrying a
 * "blueprint-id: ..." lore line redeems that blueprint into the
 * clicking player's library (idempotent per player).
 */
public class BlueprintListener implements Listener {

    private final BlueprintModule module;

    public BlueprintListener(BlueprintModule module) {
        this.module = module;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String blueprintId = BlueprintModule.blueprintIdOf(event.getItem());
        if (blueprintId == null) return;
        Player player = event.getPlayer();
        String message = module.redeem(player, blueprintId);
        if (message != null) {
            player.sendMessage(Component.text(message, NamedTextColor.GREEN));
        }
    }
}
