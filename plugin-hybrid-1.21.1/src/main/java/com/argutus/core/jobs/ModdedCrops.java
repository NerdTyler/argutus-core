package com.argutus.core.jobs;

/**
 * Maturity checks for modded crops (hybrid build only).
 *
 * On the Youer hybrid, BlockData for modded blocks is a generic
 * CraftBlockData wrapper that does NOT implement Bukkit's Ageable
 * interface - verified live by the ArgutusProbe diagnostic on
 * 2026-11-25: 0 of 178 probed modded blocks (every Pam's HarvestCraft
 * crop and tree fruit among them) reported Ageable. The vanilla Farmer
 * maturity gate can therefore never pass for a modded crop, so for the
 * materials listed in jobs.modded-crops the age is read from the
 * BlockData state string instead (e.g.
 * "pamhc2crops:pamtomatocrop[age=7]"). Pam's crops and tree fruits all
 * use the vanilla-style age property with maximum 7 (read from the
 * jars' blockstate tables), configured as jobs.modded-crop-max-age.
 *
 * Pure string logic, Bukkit-free, unit-tested.
 */
public final class ModdedCrops {

    private ModdedCrops() {
    }

    /**
     * The integer value of the "age" block-state property in a Bukkit
     * BlockData string ("modid:block[prop=value,...]"), or -1 when the
     * block has no age property.
     */
    public static int ageOf(String blockDataString) {
        if (blockDataString == null) return -1;
        int open = blockDataString.indexOf('[');
        int close = blockDataString.lastIndexOf(']');
        if (open < 0 || close <= open) return -1;
        for (String token : blockDataString.substring(open + 1, close).split(",")) {
            int eq = token.indexOf('=');
            if (eq <= 0) continue;
            if (!token.substring(0, eq).trim().equals("age")) continue;
            try {
                return Integer.parseInt(token.substring(eq + 1).trim());
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return -1;
    }

    /** True when the block state carries an age at or past the crop's maximum. */
    public static boolean isMature(String blockDataString, int maxAge) {
        int age = ageOf(blockDataString);
        return age >= 0 && age >= maxAge;
    }
}
