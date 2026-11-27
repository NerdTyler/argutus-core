package com.argutus.core.essentials;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Feeds the /back tracker (every teleport records where the player came from;
 * death overwrites the point with the death location so /back after respawn
 * returns there), clears AFK on movement, and drops per-player runtime state
 * on quit.
 */
public class EssentialsListener implements Listener {

    private final EssentialsModule module;

    public EssentialsListener(EssentialsModule module) {
        this.module = module;
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        Location from = event.getFrom();
        if (from != null && from.getWorld() != null) {
            module.setBackLocation(event.getPlayer().getUniqueId(), Locations.fromBukkit(from));
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        module.setBackLocation(player.getUniqueId(), Locations.fromBukkit(player.getLocation()));
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (!module.isAfk(event.getPlayer().getUniqueId())) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;
        if (from.getBlockX() != to.getBlockX() || from.getBlockY() != to.getBlockY()
                || from.getBlockZ() != to.getBlockZ()) {
            module.clearAfk(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        module.onPlayerQuit(event.getPlayer().getUniqueId());
    }
}
