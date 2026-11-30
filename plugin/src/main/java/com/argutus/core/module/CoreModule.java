package com.argutus.core.module;

import java.util.List;

/**
 * One feature module of ArgutusCore. Phase 1 ships Essentials; Phase 2 (jobs)
 * and Phase 3 (skills) implement this same interface and register alongside it.
 */
public interface CoreModule {

    String name();

    /** Enables the module. Returns false when the module disabled itself
     *  (e.g. a hard dependency is missing); the plugin keeps loading. */
    boolean enable();

    void disable();

    /** Re-reads the module's config values after /core reload. */
    default void reload() {
    }

    /** Lines shown for this module by /core help. */
    default List<String> helpLines() {
        return List.of();
    }

    /**
     * The command (no leading slash) that opens this module's GUI, or
     * null when the module has no GUI leg. The /core menu hub reads
     * this alongside {@link #helpLines()} from the one live module
     * list, so the hub and /core help can never diverge: a module
     * with a menu appears in the hub as a button dispatching this
     * command as the player (the performCommand pattern), and a
     * module without one appears as a plain info tile.
     */
    default String menuCommand() {
        return null;
    }
}
