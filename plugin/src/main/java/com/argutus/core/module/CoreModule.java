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
}
