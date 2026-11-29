package com.argutus.core.module;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Audit MED-12: the module seam finder is a per-call lookup, so a
 * module that only appears in the list later (it enabled late) is
 * found by the next call - the one-shot enable-time scan this replaces
 * cached "absent" for the whole session.
 */
class ModuleLookupTest {

    private static class StubModule implements CoreModule {
        private final String name;

        StubModule(String name) {
            this.name = name;
        }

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
    }

    private static final class AlphaModule extends StubModule {
        AlphaModule() {
            super("alpha");
        }
    }

    private static final class BetaModule extends StubModule {
        BetaModule() {
            super("beta");
        }
    }

    @Test
    void findsModuleOfRequestedType() {
        AlphaModule alpha = new AlphaModule();
        BetaModule beta = new BetaModule();
        List<CoreModule> modules = List.of(alpha, beta);
        assertSame(alpha, ModuleLookup.find(modules, AlphaModule.class));
        assertSame(beta, ModuleLookup.find(modules, BetaModule.class));
    }

    @Test
    void absentModuleReturnsNull() {
        List<CoreModule> modules = List.of(new AlphaModule());
        assertNull(ModuleLookup.find(modules, BetaModule.class));
        assertNull(ModuleLookup.find(List.of(), BetaModule.class));
        assertNull(ModuleLookup.find(null, BetaModule.class));
    }

    @Test
    void lateEnabledModuleIsPickedUpOnNextCall() {
        List<CoreModule> modules = new ArrayList<>();
        modules.add(new AlphaModule());
        assertNull(ModuleLookup.find(modules, BetaModule.class));
        BetaModule beta = new BetaModule();
        modules.add(beta); // the sibling enables after the first lookup
        assertSame(beta, ModuleLookup.find(modules, BetaModule.class));
    }
}
