package com.argutus.core.livestock;

/**
 * The livestock provenance law (Phase 5 spec), as pure predicates the
 * listener and module consult - Bukkit-free, so the whole rule set is
 * unit-testable. The persistent-data key names live here too; the
 * module builds its NamespacedKeys from them.
 *
 * The law in one breath: provenance is created ONLY when a player
 * breeds an animal; an animal without provenance earns nothing for
 * any livestock activity (spawner, spawn-egg, shop and wild animals
 * alike - the crop side's placed-block rule, applied to animals); a
 * wild-caught adult never gains provenance itself, only its
 * player-bred offspring carry it.
 */
public final class Provenance {

    /** Byte tag: this animal carries farmer provenance. */
    public static final String KEY_FARMER = "livestock_farmer";
    /** String tag: UUID of the player whose breeding created the provenance. */
    public static final String KEY_BREEDER = "livestock_breeder";
    /** Byte tag: this provenance baby's raising credit has not been paid yet. */
    public static final String KEY_RAISED_UNPAID = "livestock_raised_unpaid";
    /** Byte tag on an egg ITEM entity: laid by a provenance chicken. */
    public static final String KEY_EGG = "livestock_egg";

    private Provenance() {
    }

    /** A breeding creates provenance only when the breeder is a player. */
    public static boolean breedCreatesProvenance(boolean breederIsPlayer) {
        return breederIsPlayer;
    }

    /** Repeatable harvests (shearing, milking, egg collection) pay only on provenance animals. */
    public static boolean harvestPays(boolean provenance) {
        return provenance;
    }

    /**
     * Slaughter pays only a provenance ADULT. A newborn is worth
     * nothing; a raised adult is the product.
     */
    public static boolean slaughterPays(boolean provenance, boolean adult) {
        return provenance && adult;
    }

    /** The raising credit falls due when a provenance baby reaches adulthood unpaid. */
    public static boolean raisingDue(boolean provenance, boolean raisedUnpaid, boolean adult) {
        return provenance && raisedUnpaid && adult;
    }

    /**
     * Per-animal activity cooldown gate (milking above all: vanilla
     * milking has no built-in cooldown, so without this gate one cow
     * is a money printer). A non-positive cooldown disables the gate;
     * no recorded use is always ready; the boundary instant is ready.
     */
    public static boolean cooldownReady(long lastMillis, long nowMillis, long cooldownMillis) {
        if (cooldownMillis <= 0) return true;
        if (lastMillis <= 0) return true;
        return nowMillis - lastMillis >= cooldownMillis;
    }
}
