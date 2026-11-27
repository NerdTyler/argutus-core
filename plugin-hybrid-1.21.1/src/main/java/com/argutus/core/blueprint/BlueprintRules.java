package com.argutus.core.blueprint;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Pure blueprint rules: per-type capture requirements and the
 * player-level access predicate.
 *
 * Capture validation never blocks a capture. A design captured for a
 * typed building that lacks the type's required functional points is
 * downgraded to GENERIC with an explanatory note, so the player's work
 * is always saved - it just does not claim a type it has not earned.
 */
public final class BlueprintRules {

    /**
     * Building type -> functional points a capture of that type must
     * define. Types not listed here (and GENERIC itself) require nothing.
     */
    public static final Map<String, Set<String>> REQUIRED_POINTS = Map.of(
            "PRISON", Set.of("cells", "guard-post"),
            "JAIL", Set.of("cells", "guard-post"),
            "SCHOOL", Set.of("classroom"),
            "TEMPLE", Set.of("altar"),
            "GENERIC", Set.of());

    private BlueprintRules() {
    }

    /** Required functional points missing from this blueprint (empty = valid). */
    public static Set<String> missingRequirements(Blueprint blueprint) {
        Set<String> required = REQUIRED_POINTS.getOrDefault(blueprint.buildingType(), Set.of());
        Set<String> missing = new TreeSet<>(required);
        missing.removeAll(blueprint.functionalPoints().keySet());
        return missing;
    }

    /** The outcome of validating a capture: the blueprint to store, and why. */
    public record Validation(Blueprint blueprint, boolean downgraded, String note) {
    }

    /**
     * Validates a captured (or imported) design against its type's
     * requirements. Valid designs pass through untouched; a typed design
     * missing required points comes back as a GENERIC copy carrying a
     * note that names what was missing.
     */
    public static Validation validateCapture(Blueprint blueprint) {
        Set<String> missing = missingRequirements(blueprint);
        if (missing.isEmpty() || "GENERIC".equals(blueprint.buildingType())) {
            return new Validation(blueprint, false, null);
        }
        String note = "Saved as GENERIC: a " + blueprint.buildingType()
                + " needs functional point(s) " + String.join(", ", missing) + ".";
        return new Validation(blueprint.withType("GENERIC", note), true, note);
    }

    /**
     * Player-level library access: may this player use this blueprint?
     *
     * The author always can. Stock blueprints are public by definition.
     * Anyone who redeemed a blueprint item for the design can. Beyond
     * that the sharing level rules: PUBLIC is everyone, FACTION is the
     * supplied faction member set, PRIVATE is nobody else.
     */
    public static boolean canAccess(UUID player, Blueprint blueprint,
                                    Set<UUID> factionMemberIds, Set<String> redeemedIds) {
        if (blueprint.isStock()) return true;
        if (player != null && player.toString().equals(blueprint.authorUuid())) return true;
        if (redeemedIds != null && redeemedIds.contains(blueprint.id())) return true;
        return switch (blueprint.sharing()) {
            case PUBLIC -> true;
            case FACTION -> factionMemberIds != null && player != null
                    && factionMemberIds.contains(player);
            case PRIVATE -> false;
        };
    }
}
