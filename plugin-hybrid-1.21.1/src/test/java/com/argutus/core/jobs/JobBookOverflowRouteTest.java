package com.argutus.core.jobs;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * The Phase 3 hand-off: once the skills module routes overflow live, the
 * jobs module drains exactly the converted amount back out of the bank so
 * XP is never both banked and awarded.
 */
class JobBookOverflowRouteTest {

    private static final List<Double> MULTIPLIERS = List.of(1.0, 0.7, 0.45);
    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);

    private JobBook bookAtCap(UUID player) {
        JobBook book = new JobBook();
        book.join(player, Job.MINER, 0L, 3, 0L);
        book.earn(player, Job.MINER, 1000.0, DAY, 1000.0, MULTIPLIERS); // fills the cap
        return book;
    }

    @Test
    void removeBankedXpDrainsExactlyWhatOverflowed() {
        UUID player = UUID.randomUUID();
        JobBook book = bookAtCap(player);
        book.earn(player, Job.MINER, 25.0, DAY, 1000.0, MULTIPLIERS); // 25 banks
        assertEquals(25.0, book.data(player).bankedXp().get("mining"));
        book.removeBankedXp(player, "mining", 25.0);
        assertFalse(book.data(player).bankedXp().containsKey("mining"));
    }

    @Test
    void removeBankedXpSupportsPartialDrains() {
        UUID player = UUID.randomUUID();
        JobBook book = bookAtCap(player);
        book.earn(player, Job.MINER, 25.0, DAY, 1000.0, MULTIPLIERS);
        book.removeBankedXp(player, "mining", 10.0);
        assertEquals(15.0, book.data(player).bankedXp().get("mining"));
    }

    @Test
    void removeBankedXpClampsOverDrainsAndIgnoresUnknowns() {
        UUID player = UUID.randomUUID();
        JobBook book = bookAtCap(player);
        book.earn(player, Job.MINER, 25.0, DAY, 1000.0, MULTIPLIERS);
        book.removeBankedXp(player, "mining", 999.0); // more than banked: clears, never negative
        assertFalse(book.data(player).bankedXp().containsKey("mining"));
        book.removeBankedXp(player, "fishing", 5.0);  // unknown bucket: no-op
        book.removeBankedXp(UUID.randomUUID(), "mining", 5.0); // unknown player: no-op
        book.removeBankedXp(player, "mining", 0.0);   // zero amount: no-op
    }
}
