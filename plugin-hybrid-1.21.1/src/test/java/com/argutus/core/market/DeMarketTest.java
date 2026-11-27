package com.argutus.core.market;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeMarketTest {

    /**
     * Stand-in for the Bukkit material registry (which cannot initialize
     * off-server): accepts exactly the names a real registry would know.
     */
    private static final Set<String> KNOWN = Set.of(
            "DIAMOND", "STONE", "OAK_LOG", "IRON_INGOT", "GOLD_INGOT");
    private static final Function<String, String> RESOLVER =
            candidate -> KNOWN.contains(candidate) ? candidate : null;

    @Test
    void normalizeKeyStripsNamespaceAndCase() {
        assertEquals("OAK_LOG", DeMarket.normalizeKey("minecraft:oak_log"));
        assertEquals("STONE", DeMarket.normalizeKey(" stone "));
        assertEquals("DIAMOND", DeMarket.normalizeKey("DIAMOND"));
        assertNull(DeMarket.normalizeKey(""));
        assertNull(DeMarket.normalizeKey(null));
    }

    @Test
    void extractKeepsOnlyResolvedNames() {
        List<String> names = DeMarket.extractMaterialNames(Set.of(
                "DIAMOND", "stone", "minecraft:oak_log",
                "NOT_A_MATERIAL", "AIR", "", "value", "stock"), RESOLVER);
        assertEquals(List.of("DIAMOND", "OAK_LOG", "STONE"), names);
    }

    @Test
    void extractHandlesNullAndEmpty() {
        assertTrue(DeMarket.extractMaterialNames(null, RESOLVER).isEmpty());
        assertTrue(DeMarket.extractMaterialNames(Set.of(), RESOLVER).isEmpty());
    }

    @Test
    void discoverReadsTopLevelMaterialKeys(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("materials.yml"), """
                DIAMOND:
                  value: 100.0
                STONE:
                  value: 1.0
                GARBAGE_KEY:
                  value: 1.0
                """);
        assertEquals(List.of("DIAMOND", "STONE"), DeMarket.discover(dir.toFile(), RESOLVER));
    }

    @Test
    void discoverReadsNestedMaterialsSection(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("materials.yml"), """
                materials:
                  IRON_INGOT:
                    value: 10.0
                  GOLD_INGOT:
                    value: 25.0
                """);
        assertEquals(List.of("GOLD_INGOT", "IRON_INGOT"), DeMarket.discover(dir.toFile(), RESOLVER));
    }

    @Test
    void discoverYieldsEmptyOnMissingData(@TempDir Path dir) {
        assertTrue(DeMarket.discover(dir.toFile(), RESOLVER).isEmpty());
        assertTrue(DeMarket.discover(null, RESOLVER).isEmpty());
        assertTrue(DeMarket.discover(dir.resolve("nope").toFile(), RESOLVER).isEmpty());
    }
}
