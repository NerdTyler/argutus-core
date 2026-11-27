package com.argutus.core.blueprint;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure blueprint arithmetic: bill of materials, palette, footprint,
 * the authorship checksum, share codes and royalty math. No Bukkit
 * types, so every rule here unit-tests without a server.
 */
public final class BlueprintMath {

    /** Default royalty rate (fraction of build cost paid to the author). */
    public static final double DEFAULT_ROYALTY_RATE = 0.05;

    private static final char[] CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789".toCharArray();

    private BlueprintMath() {
    }

    // ------------------------------------------------------------ parsing

    /**
     * Splits one block-map entry "dx,dy,dz,MATERIAL" into its parts.
     * Returns {dx, dy, dz} and writes the material into {@code out[0]},
     * or null when the entry is malformed.
     */
    static int[] parseEntry(String entry, String[] out) {
        if (entry == null) return null;
        int lastComma = entry.lastIndexOf(',');
        if (lastComma < 0) return null;
        String material = entry.substring(lastComma + 1).trim();
        String[] coords = entry.substring(0, lastComma).split(",");
        if (coords.length != 3 || material.isEmpty()) return null;
        try {
            int[] xyz = {Integer.parseInt(coords[0].trim()),
                    Integer.parseInt(coords[1].trim()),
                    Integer.parseInt(coords[2].trim())};
            if (out != null) out[0] = material;
            return xyz;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------ derived

    /** Material -> count over the block map. Malformed entries are skipped. */
    public static Map<String, Integer> billOfMaterials(List<String> blockMap) {
        Map<String, Integer> bill = new TreeMap<>();
        String[] material = new String[1];
        for (String entry : blockMap) {
            if (parseEntry(entry, material) == null) continue;
            bill.merge(material[0], 1, Integer::sum);
        }
        return bill;
    }

    /** Distinct materials in the block map, sorted. */
    public static List<String> palette(List<String> blockMap) {
        return new ArrayList<>(billOfMaterials(blockMap).keySet());
    }

    /**
     * {width, depth, height} of the bounding box over all block entries
     * (max - min + 1 per axis). An empty (or fully malformed) map is 0,0,0.
     */
    public static int[] footprint(List<String> blockMap) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        boolean any = false;
        for (String entry : blockMap) {
            int[] xyz = parseEntry(entry, null);
            if (xyz == null) continue;
            any = true;
            minX = Math.min(minX, xyz[0]);
            maxX = Math.max(maxX, xyz[0]);
            minY = Math.min(minY, xyz[1]);
            maxY = Math.max(maxY, xyz[1]);
            minZ = Math.min(minZ, xyz[2]);
            maxZ = Math.max(maxZ, xyz[2]);
        }
        if (!any) return new int[]{0, 0, 0};
        return new int[]{maxX - minX + 1, maxZ - minZ + 1, maxY - minY + 1};
    }

    // ------------------------------------------------------------ checksum

    /**
     * The canonical serialization the checksum seals: identity, authorship,
     * building type, the block map (sorted, so entry order cannot fork the
     * seal) and the functional points (sorted by name). Sharing level and
     * the free-text note are deliberately NOT sealed - they are library
     * metadata, not part of the design or its authorship.
     */
    public static String canonical(Blueprint blueprint) {
        StringBuilder out = new StringBuilder();
        out.append("blueprint-v1\n");
        out.append("id=").append(blueprint.id()).append('\n');
        out.append("name=").append(blueprint.name()).append('\n');
        out.append("author=").append(blueprint.authorName()).append('\n');
        out.append("author-uuid=").append(blueprint.authorUuid()).append('\n');
        out.append("type=").append(blueprint.buildingType()).append('\n');
        out.append("blocks:\n");
        List<String> blocks = new ArrayList<>(blueprint.blockMap());
        blocks.sort(null);
        for (String block : blocks) out.append(block).append('\n');
        out.append("points:\n");
        for (Map.Entry<String, String> point : new TreeMap<>(blueprint.functionalPoints()).entrySet()) {
            out.append(point.getKey()).append('=').append(point.getValue()).append('\n');
        }
        return out.toString();
    }

    /** SHA-256 (lowercase hex) over the canonical serialization. */
    public static String checksum(Blueprint blueprint) {
        return sha256Hex(canonical(blueprint));
    }

    /** True when the blueprint's current contents still match a checksum. */
    public static boolean verify(Blueprint blueprint, String expectedChecksum) {
        return expectedChecksum != null && expectedChecksum.equals(checksum(blueprint));
    }

    /** An 8-character share code derived from the blueprint id + checksum. */
    public static String shareCode(Blueprint blueprint) {
        byte[] hash = sha256((blueprint.id() + ":" + checksum(blueprint))
                .getBytes(StandardCharsets.UTF_8));
        StringBuilder code = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            code.append(CODE_ALPHABET[(hash[i] & 0xFF) % CODE_ALPHABET.length]);
        }
        return code.toString();
    }

    // ------------------------------------------------------------ royalty

    /**
     * Royalty due to a blueprint's author when a build starts:
     * build cost estimate times the configured rate, rounded to cents.
     * Stock blueprints earn nothing (there is no author to pay), and a
     * negative cost is treated as zero. The money movement itself is the
     * builder's job; this is only the math.
     */
    public static double royaltyDue(Blueprint blueprint, double buildCost, double rate) {
        if (blueprint == null || blueprint.isStock()) return 0.0;
        if (buildCost <= 0 || rate <= 0) return 0.0;
        return Math.round(buildCost * rate * 100.0) / 100.0;
    }

    // ------------------------------------------------------------ hashing

    static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static String sha256Hex(String text) {
        byte[] hash = sha256(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16));
            hex.append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }
}
