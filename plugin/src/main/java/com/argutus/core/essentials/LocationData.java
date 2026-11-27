package com.argutus.core.essentials;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bukkit-free location record (world name + coordinates). Kept free of Bukkit
 * types so the storage/logic layer can be unit-tested without a server;
 * {@link Locations} converts to and from Bukkit Locations.
 */
public record LocationData(String world, double x, double y, double z, float yaw, float pitch) {

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("world", world);
        map.put("x", x);
        map.put("y", y);
        map.put("z", z);
        map.put("yaw", (double) yaw);
        map.put("pitch", (double) pitch);
        return map;
    }

    /** Returns null when the map does not describe a usable location. */
    public static LocationData fromMap(Map<String, Object> map) {
        if (map == null) return null;
        Object world = map.get("world");
        if (!(world instanceof String name) || name.isEmpty()) return null;
        return new LocationData(name,
                num(map.get("x")), num(map.get("y")), num(map.get("z")),
                (float) num(map.get("yaw")), (float) num(map.get("pitch")));
    }

    private static double num(Object value) {
        return value instanceof Number n ? n.doubleValue() : 0.0;
    }
}
