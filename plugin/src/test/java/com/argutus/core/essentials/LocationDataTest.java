package com.argutus.core.essentials;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LocationDataTest {

    @Test
    void mapRoundTrip() {
        LocationData original = new LocationData("world_nether", -12.5, 70.0, 300.25, 90.5f, -10.25f);
        LocationData restored = LocationData.fromMap(original.toMap());
        assertEquals(original, restored);
    }

    @Test
    void missingOrBadWorldYieldsNull() {
        assertNull(LocationData.fromMap(null));
        assertNull(LocationData.fromMap(Map.of("x", 1.0)));
        Map<String, Object> bad = new HashMap<>();
        bad.put("world", 42);
        assertNull(LocationData.fromMap(bad));
    }

    @Test
    void missingNumbersDefaultToZero() {
        LocationData data = LocationData.fromMap(Map.of("world", "world"));
        assertEquals(new LocationData("world", 0, 0, 0, 0, 0), data);
    }

    @Test
    void integerValuesAreAccepted() {
        // YAML round-trips whole numbers as Integer, not Double.
        Map<String, Object> map = new HashMap<>();
        map.put("world", "world");
        map.put("x", 5);
        map.put("y", 64);
        map.put("z", -3);
        map.put("yaw", 0);
        map.put("pitch", 0);
        assertEquals(new LocationData("world", 5, 64, -3, 0, 0), LocationData.fromMap(map));
    }
}
