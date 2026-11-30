package com.argutus.core.module;

/**
 * Display formatting - the ONE home for the small text/number shapes
 * every module prints. Before 1.7.13 the two helpers below lived in
 * four identical copies each (trimNumber: JobsModule, SkillsModule,
 * LivestockMenus, LivestockCommands; capitalize: ArgutusCore,
 * CoreCommands, JobsCommands, JobsMenus). The bodies were verified
 * byte-identical before the move; behaviour is unchanged.
 */
public final class Format {

    private Format() {
    }

    /** Whole numbers print whole ("500"), anything else to two decimals ("2.50"). */
    public static String trimNumber(double value) {
        return value == Math.rint(value) ? Long.toString(Math.round(value)) : String.format("%.2f", value);
    }

    /** First letter upper-cased, the rest untouched; empty stays empty. */
    public static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
