package com.argutus.core.jobs;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlacedTrackerTest {

    @Test
    void keyFormatIsWorldAndCoords() {
        assertEquals("world;10;64;-3", PlacedTracker.key("world", 10, 64, -3));
        assertEquals("world_nether;0;70;0", PlacedTracker.key("world_nether", 0, 70, 0));
    }

    @Test
    void addContainsRemove() {
        PlacedTracker tracker = new PlacedTracker();
        String key = PlacedTracker.key("world", 1, 2, 3);
        assertFalse(tracker.contains(key));
        tracker.add(key);
        assertTrue(tracker.contains(key));
        assertEquals(1, tracker.size());
        assertTrue(tracker.remove(key));
        assertFalse(tracker.remove(key));
        assertFalse(tracker.contains(key));
    }

    @Test
    void snapshotAndLoadRoundTrip() {
        PlacedTracker tracker = new PlacedTracker();
        tracker.add(PlacedTracker.key("world", 1, 64, 1));
        tracker.add(PlacedTracker.key("world", 2, 64, 2));
        Set<String> snapshot = tracker.snapshot();

        PlacedTracker restored = new PlacedTracker();
        restored.load(List.copyOf(snapshot));
        assertEquals(2, restored.size());
        assertTrue(restored.contains(PlacedTracker.key("world", 1, 64, 1)));
        // Loading replaces, it does not merge.
        restored.load(List.of(PlacedTracker.key("world", 9, 9, 9)));
        assertEquals(1, restored.size());
        assertFalse(restored.contains(PlacedTracker.key("world", 1, 64, 1)));
    }
}
