package com.argutus.core.feller;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

/**
 * Bukkit-free tree detection (Phase 4, Tyler's order 2026-11-25 21:03):
 * flood-fills the connected log structure over a string-typed block view
 * so the whole algorithm is unit-testable without a server.
 *
 * A structure counts as a TREE only when leaves are found within the leaf
 * radius of its upper portion - that is what keeps log cabins and log
 * houses standing. Player-placed logs (per the jobs module's placed-block
 * tracker) are excluded from the fill entirely: they don't fell, don't
 * pay, don't grant XP, and don't count toward the cap.
 */
public final class TreeScan {

    public record Pos(int x, int y, int z) {
    }

    /** Read-only view of a block grid, in material names ("AIR" for empty). */
    public interface BlockView {
        String typeAt(int x, int y, int z);

        boolean isPlaced(int x, int y, int z);
    }

    /**
     * @param logs   the connected, non-placed logs, ordered for the cascade
     *               (bottom-up, then nearest the origin first)
     * @param tree   true when leaves were found near the upper portion
     * @param capped true when the fill stopped at the max-blocks cap with
     *               more connected logs left standing
     */
    public record Result(List<Pos> logs, boolean tree, boolean capped) {
        /** A fell needs a tree and at least one log beyond the one broken by hand. */
        public boolean fellable() {
            return tree && logs.size() > 1;
        }
    }

    private TreeScan() {
    }

    public static Result scan(BlockView view, int sx, int sy, int sz,
                              Set<String> logTypes, Set<String> leafTypes,
                              int maxBlocks, int leafRadius) {
        if (!logTypes.contains(view.typeAt(sx, sy, sz)) || view.isPlaced(sx, sy, sz)) {
            return new Result(List.of(), false, false);
        }

        List<Pos> logs = new ArrayList<>();
        Set<Pos> visited = new HashSet<>();
        Queue<Pos> queue = new ArrayDeque<>();
        Pos start = new Pos(sx, sy, sz);
        visited.add(start);
        queue.add(start);
        boolean capped = false;
        int maxY = sy;

        while (!queue.isEmpty()) {
            Pos p = queue.poll();
            logs.add(p);
            if (p.y() > maxY) maxY = p.y();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Pos next = new Pos(p.x() + dx, p.y() + dy, p.z() + dz);
                        if (visited.contains(next)) continue;
                        if (!logTypes.contains(view.typeAt(next.x(), next.y(), next.z()))) continue;
                        if (view.isPlaced(next.x(), next.y(), next.z())) continue;
                        if (visited.size() >= maxBlocks) {
                            capped = true;
                            continue;
                        }
                        visited.add(next);
                        queue.add(next);
                    }
                }
            }
        }

        boolean tree = hasLeavesNearTop(view, logs, sy, maxY, leafTypes, leafRadius);

        // Cascade order: lowest logs first, ties broken by distance from the
        // origin, so the tree visibly comes down from its base.
        logs.sort(Comparator.comparingInt(Pos::y)
                .thenComparingInt(p -> distanceSquared(p, sx, sy, sz)));
        return new Result(List.copyOf(logs), tree, capped);
    }

    /** Leaves must appear within leafRadius of a log in the structure's upper half. */
    private static boolean hasLeavesNearTop(BlockView view, List<Pos> logs, int baseY, int maxY,
                                            Set<String> leafTypes, int leafRadius) {
        int upperFrom = baseY + (maxY - baseY) / 2;
        for (Pos p : logs) {
            if (p.y() < upperFrom) continue;
            for (int dx = -leafRadius; dx <= leafRadius; dx++) {
                for (int dy = -leafRadius; dy <= leafRadius; dy++) {
                    for (int dz = -leafRadius; dz <= leafRadius; dz++) {
                        if (leafTypes.contains(view.typeAt(p.x() + dx, p.y() + dy, p.z() + dz))) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static int distanceSquared(Pos p, int sx, int sy, int sz) {
        int dx = p.x() - sx;
        int dy = p.y() - sy;
        int dz = p.z() - sz;
        return dx * dx + dy * dy + dz * dz;
    }
}
