package com.argutus.core.module;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.7.9 GUI-flow fix pass (audit S5): ChatPrompt instances are
 * per-module, so the claim on a player is arbitrated globally - one
 * armed prompt per player across all instances, and only the
 * claiming instance may consume the answer. These pin the
 * arbitration the chat handlers consult.
 */
class ChatPromptClaimTest {

    private final ChatPrompt essentials = new ChatPrompt(null);
    private final ChatPrompt blueprints = new ChatPrompt(null);

    @Test
    void firstClaimIsFreeAndOwned() {
        UUID player = UUID.randomUUID();
        assertNull(ChatPrompt.claim(player, essentials));
        assertTrue(ChatPrompt.ownsClaim(player, essentials));
        assertFalse(ChatPrompt.ownsClaim(player, blueprints));
        ChatPrompt.releaseClaim(player, essentials);
    }

    @Test
    void aSecondInstancesAskDisplacesTheFirst() {
        UUID player = UUID.randomUUID();
        ChatPrompt.claim(player, essentials);
        ChatPrompt displaced = ChatPrompt.claim(player, blueprints);
        assertEquals(essentials, displaced, "the displaced owner is reported");
        assertFalse(ChatPrompt.ownsClaim(player, essentials),
                "the displaced instance may no longer consume the answer");
        assertTrue(ChatPrompt.ownsClaim(player, blueprints));
        ChatPrompt.releaseClaim(player, blueprints);
    }

    @Test
    void reaskingOnTheSameInstanceIsNotADisplacement() {
        UUID player = UUID.randomUUID();
        ChatPrompt.claim(player, essentials);
        assertNull(ChatPrompt.claim(player, essentials),
                "asking a second question on one instance replaces quietly");
        assertTrue(ChatPrompt.ownsClaim(player, essentials));
        ChatPrompt.releaseClaim(player, essentials);
    }

    @Test
    void onlyTheOwnerCanRelease() {
        UUID player = UUID.randomUUID();
        ChatPrompt.claim(player, essentials);
        ChatPrompt.releaseClaim(player, blueprints);
        assertTrue(ChatPrompt.ownsClaim(player, essentials),
                "a non-owner's release (e.g. its quit handler) must not clear the claim");
        ChatPrompt.releaseClaim(player, essentials);
        assertFalse(ChatPrompt.ownsClaim(player, essentials));
    }

    @Test
    void claimsArePerPlayer() {
        UUID one = UUID.randomUUID();
        UUID two = UUID.randomUUID();
        ChatPrompt.claim(one, essentials);
        assertNull(ChatPrompt.claim(two, blueprints));
        assertTrue(ChatPrompt.ownsClaim(one, essentials));
        assertTrue(ChatPrompt.ownsClaim(two, blueprints));
        ChatPrompt.releaseClaim(one, essentials);
        ChatPrompt.releaseClaim(two, blueprints);
    }
}
