package com.argutus.core.essentials;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomeBookTest {

    private static final LocationData LOC = new LocationData("world", 1, 64, 1, 0, 0);
    private static final LocationData LOC2 = new LocationData("world", 9, 64, 9, 0, 0);

    @Test
    void addAndGetAreCaseInsensitive() {
        HomeBook book = new HomeBook();
        UUID player = UUID.randomUUID();
        assertEquals(HomeBook.SetResult.ADDED, book.setHome(player, "Base", LOC, 3));
        assertTrue(book.getHome(player, "BASE").isPresent());
        assertEquals(LOC, book.getHome(player, "base").orElseThrow());
    }

    @Test
    void defaultNameUsedWhenBlank() {
        HomeBook book = new HomeBook();
        UUID player = UUID.randomUUID();
        book.setHome(player, null, LOC, 3);
        assertEquals(List.of("home"), book.homeNames(player));
        assertTrue(book.getHome(player, "").isPresent());
    }

    @Test
    void limitBlocksNewHomesButNotUpdates() {
        HomeBook book = new HomeBook();
        UUID player = UUID.randomUUID();
        assertEquals(HomeBook.SetResult.ADDED, book.setHome(player, "a", LOC, 2));
        assertEquals(HomeBook.SetResult.ADDED, book.setHome(player, "b", LOC, 2));
        assertEquals(HomeBook.SetResult.LIMIT_REACHED, book.setHome(player, "c", LOC, 2));
        // Re-setting an existing home is always allowed, even at the limit.
        assertEquals(HomeBook.SetResult.UPDATED, book.setHome(player, "a", LOC2, 2));
        assertEquals(LOC2, book.getHome(player, "a").orElseThrow());
        assertEquals(2, book.count(player));
    }

    @Test
    void invalidNamesRejected() {
        HomeBook book = new HomeBook();
        UUID player = UUID.randomUUID();
        assertEquals(HomeBook.SetResult.INVALID_NAME, book.setHome(player, "bad name!", LOC, 3));
        assertEquals(HomeBook.SetResult.INVALID_NAME,
                book.setHome(player, "waytoolongname12345", LOC, 3));
        assertEquals(0, book.count(player));
    }

    @Test
    void negativeLimitMeansUnlimited() {
        HomeBook book = new HomeBook();
        UUID player = UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            assertEquals(HomeBook.SetResult.ADDED, book.setHome(player, "h" + i, LOC, -1));
        }
        assertEquals(10, book.count(player));
    }

    @Test
    void removeAndSortedNames() {
        HomeBook book = new HomeBook();
        UUID player = UUID.randomUUID();
        book.setHome(player, "zeta", LOC, 5);
        book.setHome(player, "alpha", LOC, 5);
        assertEquals(List.of("alpha", "zeta"), book.homeNames(player));
        assertTrue(book.removeHome(player, "ALPHA"));
        assertFalse(book.removeHome(player, "alpha"));
        assertEquals(List.of("zeta"), book.homeNames(player));
    }

    @Test
    void playersAreIsolated() {
        HomeBook book = new HomeBook();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        book.setHome(a, "home", LOC, 3);
        assertTrue(book.getHome(b, "home").isEmpty());
        assertEquals(0, book.count(b));
    }
}
