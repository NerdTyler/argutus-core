package com.argutus.core.essentials;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TpaBookTest {

    private static final long TIMEOUT = 60_000L;

    @Test
    void requestThenAcceptDeliversRequester() {
        TpaBook book = new TpaBook();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        book.request(a, b, 1_000L);
        Optional<TpaBook.Request> accepted = book.accept(b, 2_000L, TIMEOUT);
        assertTrue(accepted.isPresent());
        assertEquals(a, accepted.orElseThrow().requester());
        // Consumed: a second accept finds nothing.
        assertTrue(book.accept(b, 2_500L, TIMEOUT).isEmpty());
    }

    @Test
    void expiredRequestsCannotBeAccepted() {
        TpaBook book = new TpaBook();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        book.request(a, b, 0L);
        assertTrue(book.pendingFor(b, TIMEOUT - 1, TIMEOUT).isPresent());
        assertTrue(book.pendingFor(b, TIMEOUT, TIMEOUT).isEmpty());
        assertTrue(book.accept(b, TIMEOUT + 1, TIMEOUT).isEmpty());
    }

    @Test
    void denyRemovesRequest() {
        TpaBook book = new TpaBook();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        book.request(a, b, 0L);
        assertTrue(book.deny(b));
        assertFalse(book.deny(b));
        assertTrue(book.pendingFor(b, 1L, TIMEOUT).isEmpty());
    }

    @Test
    void cancelRemovesOutgoingRequest() {
        TpaBook book = new TpaBook();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        book.request(a, b, 0L);
        assertTrue(book.cancel(a));
        assertFalse(book.cancel(a));
        assertTrue(book.pendingFor(b, 1L, TIMEOUT).isEmpty());
    }

    @Test
    void newRequestReplacesOutgoing() {
        TpaBook book = new TpaBook();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        book.request(a, b, 0L);
        book.request(a, c, 10L);
        // The stale request to b is gone; only c holds one.
        assertTrue(book.pendingFor(b, 20L, TIMEOUT).isEmpty());
        assertEquals(a, book.pendingFor(c, 20L, TIMEOUT).orElseThrow().requester());
    }

    @Test
    void newestIncomingWinsForTarget() {
        TpaBook book = new TpaBook();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        book.request(a, c, 0L);
        book.request(b, c, 10L);
        assertEquals(b, book.pendingFor(c, 20L, TIMEOUT).orElseThrow().requester());
        // a's outgoing pointer was cleaned up too.
        assertFalse(book.cancel(a));
    }

    @Test
    void outgoingMirrorsPendingFor() {
        // Added in 1.7.5 for the essentials GUI hub, which renders the
        // requester's own pending state from outgoing().
        TpaBook book = new TpaBook();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertTrue(book.outgoing(a, 1_000L, TIMEOUT).isEmpty());
        book.request(a, b, 1_000L);
        assertEquals(b, book.outgoing(a, 2_000L, TIMEOUT).orElseThrow().target());
        assertEquals(a, book.pendingFor(b, 2_000L, TIMEOUT).orElseThrow().requester());
        assertTrue(book.outgoing(b, 2_000L, TIMEOUT).isEmpty());
        // Expiry and replacement behave exactly like pendingFor.
        assertTrue(book.outgoing(a, 1_000L + TIMEOUT, TIMEOUT).isEmpty());
        book.request(a, b, 2_000L);
        assertTrue(book.cancel(a));
        assertTrue(book.outgoing(a, 2_500L, TIMEOUT).isEmpty());
    }

    @Test
    void clearPlayerDropsBothDirections() {
        TpaBook book = new TpaBook();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        book.request(a, b, 0L); // a -> b
        book.request(c, a, 0L); // c -> a
        book.clearPlayer(a);
        assertTrue(book.pendingFor(b, 1L, TIMEOUT).isEmpty());
        assertTrue(book.pendingFor(a, 1L, TIMEOUT).isEmpty());
        assertFalse(book.cancel(c));
    }
}
