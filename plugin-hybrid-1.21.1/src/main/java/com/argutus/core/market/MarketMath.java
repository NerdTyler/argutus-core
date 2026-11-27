package com.argutus.core.market;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure layout/amount logic for the market GUI: pagination, inventory
 * aggregation and click amounts. No Bukkit types beyond plain data, so
 * every rule here is unit-testable without a server.
 */
public final class MarketMath {

    /** Content slots per GUI page (a 6-row chest minus the control row). */
    public static final int PAGE_SIZE = 45;

    /** One inventory stack reduced to data: a material name and a count. */
    public record StackLine(String material, int amount) {
    }

    /** One aggregated inventory line: a material and its total count. */
    public record InventoryLine(String material, int total) {
    }

    private MarketMath() {
    }

    // ------------------------------------------------------------ pagination

    /** Pages needed for {@code totalItems} lines; 0 items need 0 pages. */
    public static int pageCount(int totalItems) {
        if (totalItems <= 0) return 0;
        return (totalItems + PAGE_SIZE - 1) / PAGE_SIZE;
    }

    /** Clamps a requested page into the valid range for the item count. */
    public static int clampPage(int page, int totalItems) {
        int pages = pageCount(totalItems);
        if (pages == 0) return 0;
        return Math.max(0, Math.min(page, pages - 1));
    }

    /** Index of the first line shown on {@code page}. */
    public static int pageStart(int page) {
        return Math.max(0, page) * PAGE_SIZE;
    }

    /** Index one past the last line shown on {@code page}. */
    public static int pageEnd(int page, int totalItems) {
        return Math.min(Math.max(0, totalItems), pageStart(page) + PAGE_SIZE);
    }

    // ------------------------------------------------------------ aggregation

    /**
     * Merges raw inventory stacks into one line per material with summed
     * counts, sorted by material name. Blank materials and non-positive
     * amounts are skipped; a null list yields an empty result.
     */
    public static List<InventoryLine> aggregate(List<StackLine> stacks) {
        Map<String, Integer> totals = new LinkedHashMap<>();
        if (stacks != null) {
            for (StackLine stack : stacks) {
                if (stack == null || stack.material() == null || stack.material().isBlank()
                        || stack.amount() <= 0) {
                    continue;
                }
                totals.merge(stack.material(), stack.amount(), Integer::sum);
            }
        }
        List<InventoryLine> lines = new ArrayList<>();
        totals.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> lines.add(new InventoryLine(e.getKey(), e.getValue())));
        return lines;
    }

    // ------------------------------------------------------------ click amounts

    /** A plain click sells one stack: the total, capped at the stack size. */
    public static int sellStackAmount(int total, int maxStackSize) {
        if (total <= 0) return 0;
        return Math.min(total, Math.max(1, maxStackSize));
    }

    /** A shift-click sells everything carried of the material. */
    public static int sellAllAmount(int total) {
        return Math.max(0, total);
    }

    /** Buy click amount: 1 normally, a full stack on shift-click. */
    public static int buyAmount(boolean shiftClick, int maxStackSize) {
        return shiftClick ? Math.max(1, maxStackSize) : 1;
    }

    /** Icon count for a display stack: the true total, capped at 64. */
    public static int displayAmount(int total) {
        return Math.max(1, Math.min(64, total));
    }

    // ------------------------------------------------------------ display text

    /** "DIAMOND_SWORD" -&gt; "Diamond Sword" for GUI display names. */
    public static String prettyName(String materialName) {
        if (materialName == null || materialName.isBlank()) return "";
        StringBuilder out = new StringBuilder();
        for (String word : materialName.toLowerCase().split("_")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) out.append(word.substring(1));
        }
        return out.toString();
    }
}
