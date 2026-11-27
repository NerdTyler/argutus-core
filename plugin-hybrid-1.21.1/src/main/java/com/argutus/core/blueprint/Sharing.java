package com.argutus.core.blueprint;

/**
 * Who may use a blueprint beyond its author.
 *
 * PRIVATE - the author only (plus anyone who redeemed a blueprint item).
 * FACTION - the author and the members of the author's faction.
 * PUBLIC  - everyone.
 */
public enum Sharing {
    PRIVATE,
    FACTION,
    PUBLIC;

    /** Parses a sharing level from user input; null when unrecognized. */
    public static Sharing parse(String text) {
        if (text == null) return null;
        try {
            return valueOf(text.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
