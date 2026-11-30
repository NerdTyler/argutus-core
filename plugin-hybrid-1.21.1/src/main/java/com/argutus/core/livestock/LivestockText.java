package com.argutus.core.livestock;

import java.util.List;

/**
 * The provenance law in short form - ONE text, rendered by both the
 * /livestock rules command and the GUI Rules view, so the two
 * surfaces can never drift apart (Interface Law).
 */
public final class LivestockText {

    /**
     * The not-a-Farmer notice on the herd/status pair (FA-CORE-1,
     * 1.7.8): the text status prints it to a viewer who is not a
     * Farmer, and the GUI Herd view carries the same line - ONE
     * string, both surfaces, so the datum cannot drift.
     */
    public static final String NOT_FARMER_LINE =
            "You are not a Farmer - livestock XP still accrues, but money needs /jobs join farmer.";

    public static final List<String> RULES_LINES = List.of(
            "Only animals YOU breed carry farmer provenance - and only",
            "provenance animals pay Farmer money and Farming XP.",
            "",
            "Wild, spawner, spawn-egg and shop animals earn nothing for",
            "breeding-out activities: no shear, milk, egg or slaughter pay.",
            "A wild adult never gains provenance itself - but its",
            "player-bred calves do, and so do theirs in turn.",
            "",
            "Breeding pays when real feed is eaten (the breed is the",
            "receipt). Raising pays the breeder when a bred baby grows",
            "up. Slaughter pays only for raised adults - a newborn is",
            "worth nothing.",
            "",
            "All livestock pay runs through the Farmer job: multiclass",
            "multiplier and the daily cap apply, overflow becomes",
            "Farming XP, exactly like crops.");

    private LivestockText() {
    }
}
