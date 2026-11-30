package com.argutus.core;

import com.argutus.core.module.CoreModule;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.7.6 parity mop-up (re-audit INV-#1): /core help gains its
 * GUI leg, the /core menu hub. The hub renders one row per live
 * module from the SAME list help aggregates, and this pins the
 * projection the hub renders from: order, names, help lines and
 * opener commands all come straight off the module list, so the
 * two legs cannot diverge. A module with no GUI leg projects a
 * null opener (rendered as a plain info tile).
 */
class CoreMenusTest {

    private static CoreModule stub(String name, String menuCommand, List<String> helpLines) {
        return new CoreModule() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public boolean enable() {
                return true;
            }

            @Override
            public void disable() {
            }

            @Override
            public List<String> helpLines() {
                return helpLines;
            }

            @Override
            public String menuCommand() {
                return menuCommand;
            }
        };
    }

    @Test
    void hubEntriesMirrorTheModuleList() {
        List<CoreModule> modules = List.of(
                stub("essentials", "essentials", List.of("/essentials - open the GUI")),
                stub("feller", null, List.of("Tree felling - break a tree's log")),
                stub("blueprints", "core blueprint menu", List.of("/core blueprint menu")));

        List<CoreMenus.HubEntry> entries = CoreMenus.entries(modules);

        assertEquals(3, entries.size());
        assertEquals("essentials", entries.get(0).name());
        assertEquals("essentials", entries.get(0).menuCommand());
        assertEquals(List.of("/essentials - open the GUI"), entries.get(0).helpLines());
        assertEquals("feller", entries.get(1).name());
        assertNull(entries.get(1).menuCommand());
        assertEquals(List.of("Tree felling - break a tree's log"), entries.get(1).helpLines());
        assertEquals("blueprints", entries.get(2).name());
        assertEquals("core blueprint menu", entries.get(2).menuCommand());
    }

    @Test
    void reloadTileIsAdminOnly() {
        // FA-CORE-2 (1.7.8): /core reload gains its GUI leg as a hub
        // tile offered to argutuscore.admin holders only - the same
        // rule the text completer applies when it hides "reload"
        // from non-admins. The execution gate stays in the handler.
        assertTrue(CoreMenus.showsReload(true));
        assertFalse(CoreMenus.showsReload(false));
    }

    @Test
    void bareModuleDefaultsToNoGuiLeg() {
        CoreModule bare = new CoreModule() {
            @Override
            public String name() {
                return "bare";
            }

            @Override
            public boolean enable() {
                return true;
            }

            @Override
            public void disable() {
            }
        };

        // The CoreModule defaults are the contract: no help lines,
        // no menu command - the hub must render such a module as an
        // info tile, never as a button dispatching a null command.
        assertNull(bare.menuCommand());
        assertEquals(List.of(), CoreMenus.entries(List.of(bare)).get(0).helpLines());
    }
}
