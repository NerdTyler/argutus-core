package com.argutus.core.module;

import java.util.List;

/**
 * Live lookup of a sibling module in the plugin's module list.
 *
 * Audit MED-12: module seams must resolve lazily, per call, instead of
 * scanning the list once at enable and caching the outcome. A scan
 * that runs before a sibling has enabled caches "absent" for the whole
 * session; calling this finder on each use (and caching only a
 * SUCCESSFUL find - modules never unregister mid-session) means a
 * module that enables late is picked up the next time the seam is
 * exercised.
 */
public final class ModuleLookup {

    private ModuleLookup() {
    }

    /** The first live module of the given type, or null when none is enabled (yet). */
    public static <T extends CoreModule> T find(List<CoreModule> modules, Class<T> type) {
        if (modules == null || type == null) return null;
        for (CoreModule module : modules) {
            if (type.isInstance(module)) return type.cast(module);
        }
        return null;
    }
}
