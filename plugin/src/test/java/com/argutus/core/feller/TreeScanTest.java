package com.argutus.core.feller;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TreeScanTest {

    private static final Set<String> LOGS = Set.of("OAK_LOG", "SPRUCE_LOG");
    private static final Set<String> LEAVES = Set.of("OAK_LEAVES");

    /** In-memory block grid: material names by "x;y;z", plus a placed set. */
    private static final class Grid implements TreeScan.BlockView {
        private final Map<String, String> blocks = new HashMap<>();
        private final Set<String> placed = new HashSet<>();

        Grid set(int x, int y, int z, String type) {
            blocks.put(key(x, y, z), type);
            return this;
        }

        Grid trunk(int x, int z, int fromY, int toY) {
            for (int y = fromY; y <= toY; y++) set(x, y, z, "OAK_LOG");
            return this;
        }

        Grid leaves(int x, int y, int z) {
            return set(x, y, z, "OAK_LEAVES");
        }

        Grid placed(int x, int y, int z) {
            placed.add(key(x, y, z));
            return this;
        }

        private static String key(int x, int y, int z) {
            return x + ";" + y + ";" + z;
        }

        @Override
        public String typeAt(int x, int y, int z) {
            return blocks.getOrDefault(key(x, y, z), "AIR");
        }

        @Override
        public boolean isPlaced(int x, int y, int z) {
            return placed.contains(key(x, y, z));
        }
    }

    @Test
    void treeWithLeavesFells() {
        Grid grid = new Grid().trunk(0, 0, 64, 68)
                .leaves(0, 69, 0).leaves(1, 68, 0).leaves(-1, 68, 0);
        TreeScan.Result result = TreeScan.scan(grid, 0, 64, 0, LOGS, LEAVES, 500, 2);
        assertTrue(result.tree());
        assertTrue(result.fellable());
        assertFalse(result.capped());
        assertEquals(5, result.logs().size());
        // Cascade order is bottom-up: the origin (lowest log) comes first.
        assertEquals(new TreeScan.Pos(0, 64, 0), result.logs().get(0));
        assertEquals(new TreeScan.Pos(0, 68, 0), result.logs().get(4));
    }

    @Test
    void cabinWithoutLeavesDoesNotFell() {
        // A 3x3 log wall corner, cabin-style: plenty of logs, no leaves.
        Grid grid = new Grid();
        for (int x = 0; x < 3; x++) {
            for (int y = 64; y <= 67; y++) {
                grid.set(x, y, 0, "OAK_LOG");
            }
        }
        TreeScan.Result result = TreeScan.scan(grid, 1, 64, 0, LOGS, LEAVES, 500, 2);
        assertEquals(12, result.logs().size());
        assertFalse(result.tree());
        assertFalse(result.fellable());
    }

    @Test
    void leavesFarFromTheTopDoNotMakeItATree() {
        // Leaves near the GROUND only (a bush beside a dead trunk): the
        // leaf test only looks at the upper portion, so this is no tree.
        Grid grid = new Grid().trunk(0, 0, 64, 73).leaves(1, 64, 0).leaves(0, 64, 1);
        TreeScan.Result result = TreeScan.scan(grid, 0, 64, 0, LOGS, LEAVES, 500, 1);
        assertFalse(result.tree());
        assertFalse(result.fellable());
    }

    @Test
    void capEnforcement() {
        Grid grid = new Grid().trunk(0, 0, 64, 83).leaves(0, 84, 0);
        TreeScan.Result result = TreeScan.scan(grid, 0, 64, 0, LOGS, LEAVES, 7, 2);
        assertEquals(7, result.logs().size());
        assertTrue(result.capped());
    }

    @Test
    void placedLogBreaksTheFillAndIsExcluded() {
        // A placed log mid-trunk: the fill stops there - the placed log is
        // excluded and the natural logs above it are never reached.
        Grid grid = new Grid().trunk(0, 0, 64, 70).leaves(0, 71, 0).placed(0, 67, 0);
        TreeScan.Result result = TreeScan.scan(grid, 0, 64, 0, LOGS, LEAVES, 500, 2);
        assertEquals(3, result.logs().size()); // y 64, 65, 66 only
        assertFalse(result.logs().contains(new TreeScan.Pos(0, 67, 0)));
        assertFalse(result.logs().contains(new TreeScan.Pos(0, 68, 0)));
    }

    @Test
    void placedOriginNeverScans() {
        Grid grid = new Grid().trunk(0, 0, 64, 68).leaves(0, 69, 0).placed(0, 64, 0);
        TreeScan.Result result = TreeScan.scan(grid, 0, 64, 0, LOGS, LEAVES, 500, 2);
        assertTrue(result.logs().isEmpty());
        assertFalse(result.fellable());
    }

    @Test
    void diagonalConnectivityCounts() {
        // A leaning trunk: each log touches the next only diagonally.
        Grid grid = new Grid()
                .set(0, 64, 0, "OAK_LOG")
                .set(1, 65, 0, "OAK_LOG")
                .set(2, 66, 1, "SPRUCE_LOG")
                .set(3, 67, 1, "OAK_LOG")
                .leaves(3, 68, 1);
        TreeScan.Result result = TreeScan.scan(grid, 0, 64, 0, LOGS, LEAVES, 500, 2);
        assertEquals(4, result.logs().size());
        assertTrue(result.fellable());
    }

    @Test
    void loneLogWithLeavesIsNotFellable() {
        // A single log (a stump with leaves on it) is a tree by the leaf
        // test but has nothing to cascade - not fellable.
        Grid grid = new Grid().set(0, 64, 0, "OAK_LOG").leaves(0, 65, 0);
        TreeScan.Result result = TreeScan.scan(grid, 0, 64, 0, LOGS, LEAVES, 500, 2);
        assertTrue(result.tree());
        assertEquals(1, result.logs().size());
        assertFalse(result.fellable());
    }

    @Test
    void nonLogOriginScansNothing() {
        Grid grid = new Grid().set(0, 64, 0, "STONE");
        TreeScan.Result result = TreeScan.scan(grid, 0, 64, 0, LOGS, LEAVES, 500, 2);
        assertTrue(result.logs().isEmpty());
        assertFalse(result.tree());
    }
}
