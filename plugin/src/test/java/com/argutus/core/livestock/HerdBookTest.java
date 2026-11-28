package com.argutus.core.livestock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Herd tallies: adults/young per species, totals, display names. */
class HerdBookTest {

    @Test
    void countsAdultsAndYoungPerSpecies() {
        HerdBook book = new HerdBook();
        book.add("COW", true);
        book.add("COW", true);
        book.add("COW", false);
        book.add("PIG", false);

        assertEquals(new HerdBook.SpeciesCount(2, 1), book.species().get("COW"));
        assertEquals(new HerdBook.SpeciesCount(0, 1), book.species().get("PIG"));
        assertEquals(3, book.species().get("COW").total());
        assertEquals(4, book.totalAnimals());
        assertEquals(2, book.totalSpecies());
    }

    @Test
    void speciesComeOutInDeterministicOrder() {
        HerdBook book = new HerdBook();
        book.add("SHEEP", true);
        book.add("COW", true);
        book.add("PIG", true);
        assertEquals(java.util.List.of("COW", "PIG", "SHEEP"),
                java.util.List.copyOf(book.species().keySet()));
    }

    @Test
    void emptyBookIsEmpty() {
        HerdBook book = new HerdBook();
        assertTrue(book.isEmpty());
        assertEquals(0, book.totalAnimals());
        assertEquals(0, book.totalSpecies());
    }

    @Test
    void keysAreCaseInsensitive() {
        HerdBook book = new HerdBook();
        book.add("cow", true);
        assertEquals(new HerdBook.SpeciesCount(1, 0), book.species().get("COW"));
    }

    @Test
    void displayNamesTitleCase() {
        assertEquals("Cow", HerdBook.display("COW"));
        assertEquals("Cave Spider", HerdBook.display("CAVE_SPIDER"));
        assertEquals("Mooshroom", HerdBook.display("MOOSHROOM"));
    }
}
