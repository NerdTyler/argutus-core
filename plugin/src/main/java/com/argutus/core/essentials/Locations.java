package com.argutus.core.essentials;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/** Converts between Bukkit Locations and the Bukkit-free LocationData record. */
public final class Locations {

    private Locations() {
    }

    public static LocationData fromBukkit(Location location) {
        return new LocationData(
                location.getWorld() != null ? location.getWorld().getName() : "world",
                location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
    }

    /** Returns null when the stored world no longer exists. */
    public static Location toBukkit(LocationData data) {
        if (data == null) return null;
        World world = Bukkit.getWorld(data.world());
        if (world == null) return null;
        return new Location(world, data.x(), data.y(), data.z(), data.yaw(), data.pitch());
    }
}
