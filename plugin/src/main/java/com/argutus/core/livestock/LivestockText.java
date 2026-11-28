package com.argutus.core.livestock;

import java.util.List;

/**
 * The provenance law in short form - ONE text, rendered by both the
 * /livestock rules command and the GUI Rules view, so the two
 * surfaces can never drift apart (Interface Law).
 */
public final class LivestockText {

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
