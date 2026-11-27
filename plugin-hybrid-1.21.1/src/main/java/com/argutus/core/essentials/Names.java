package com.argutus.core.essentials;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Shared name rules for homes and warps: case-insensitive (stored lowercase),
 * 1-16 characters of letters, digits, underscore or dash. An empty home name
 * means the default home.
 */
public final class Names {

    public static final String DEFAULT_HOME = "home";

    private static final Pattern VALID = Pattern.compile("[a-z0-9_-]{1,16}");

    private Names() {
    }

    /** Trims and lowercases. Null/blank becomes the default home name. */
    public static String normalize(String raw) {
        if (raw == null) return DEFAULT_HOME;
        String name = raw.trim().toLowerCase(Locale.ROOT);
        return name.isEmpty() ? DEFAULT_HOME : name;
    }

    /** Trims and lowercases without substituting a default (for warps). */
    public static String normalizeStrict(String raw) {
        if (raw == null) return "";
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValid(String normalized) {
        return normalized != null && VALID.matcher(normalized).matches();
    }
}
