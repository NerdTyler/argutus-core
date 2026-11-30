package com.argutus.core.blueprint;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.7.5 completion extension: every argument position offers its
 * real candidates, and the blueprint ids offered at read positions
 * are exactly the sender-accessible set the caller gathered (the
 * privacy gate - a design the sender cannot open is never advertised
 * there). The 1.7.7 pre-deploy fix (PD-CORE-1): the approve position
 * and the revoke fallback offer the unfiltered set instead, because
 * those handlers resolve any design by name behind the approve
 * permission - completion mirrors the handler's reach. The third id
 * below ("keep-999xyz") stands for another author's PRIVATE design:
 * present in the store, absent from the accessible set.
 */
class BlueprintCommandsTest {

    private static final BlueprintCommands.CompletionData DATA = new BlueprintCommands.CompletionData(
            List.of("cottage-abc123", "temple-def456"),
            List.of("cottage-abc123", "temple-def456", "keep-999xyz"),
            List.of("argutus", "merchants"),
            List.of("GENERIC", "PRISON", "SCHOOL", "TEMPLE"),
            List.of("altar", "cells", "classroom", "guard-post"),
            List.of("keep.json", "mill.json"),
            List.of("CODEONE", "CODETWO"),
            Map.of("argutus", List.of("cottage-abc123")));

    @Test
    void subcommandsCompleteWithPrefixFilter() {
        assertEquals(List.of("capture"),
                BlueprintCommands.complete(DATA, new String[]{"cap"}));
        assertTrue(BlueprintCommands.complete(DATA, new String[]{""})
                .containsAll(List.of("mark", "point", "capture", "list", "info", "share",
                        "approve", "category", "revoke", "export", "import", "importfile",
                        "item", "menu")));
    }

    @Test
    void secondArgumentFollowsTheSubcommand() {
        assertEquals(List.of("a", "b"),
                BlueprintCommands.complete(DATA, new String[]{"mark", ""}));
        assertEquals(List.of("GENERIC", "PRISON", "SCHOOL", "TEMPLE"),
                BlueprintCommands.complete(DATA, new String[]{"capture", ""}));
        assertEquals(List.of("altar", "cells", "classroom", "guard-post"),
                BlueprintCommands.complete(DATA, new String[]{"point", ""}));
        assertEquals(DATA.blueprintIds(),
                BlueprintCommands.complete(DATA, new String[]{"info", ""}));
        assertEquals(DATA.blueprintIds(),
                BlueprintCommands.complete(DATA, new String[]{"item", ""}));
        // Approval flows complete the faction position with known factions.
        assertEquals(DATA.factions(),
                BlueprintCommands.complete(DATA, new String[]{"approve", ""}));
        assertEquals(DATA.factions(),
                BlueprintCommands.complete(DATA, new String[]{"category", ""}));
        assertEquals(DATA.factions(),
                BlueprintCommands.complete(DATA, new String[]{"revoke", ""}));
        assertEquals(List.of("CODEONE", "CODETWO"),
                BlueprintCommands.complete(DATA, new String[]{"import", ""}));
        assertEquals(List.of("keep.json", "mill.json"),
                BlueprintCommands.complete(DATA, new String[]{"importfile", ""}));
        assertEquals(List.of(), BlueprintCommands.complete(DATA, new String[]{"list", ""}));
    }

    @Test
    void thirdAndFourthArgumentsComplete() {
        assertEquals(List.of("private", "faction", "public"),
                BlueprintCommands.complete(DATA, new String[]{"share", "cottage-abc123", ""}));
        // Approve completes the handler's reach: every design in the
        // store, including ones the sender cannot open (PD-CORE-1).
        assertEquals(DATA.approvableIds(),
                BlueprintCommands.complete(DATA, new String[]{"approve", "argutus", ""}));
        assertEquals(List.of("once", "library"),
                BlueprintCommands.complete(DATA, new String[]{"approve", "argutus", "cottage-abc123", ""}));
        assertEquals(DATA.types(),
                BlueprintCommands.complete(DATA, new String[]{"category", "argutus", ""}));
        assertEquals(List.of("on", "off"),
                BlueprintCommands.complete(DATA, new String[]{"category", "argutus", "TEMPLE", ""}));
        // Revoke completes the designs the named faction actually approved.
        assertEquals(List.of("cottage-abc123"),
                BlueprintCommands.complete(DATA, new String[]{"revoke", "argutus", ""}));
        // Unknown faction falls back to the handler's reach, like approve.
        assertEquals(DATA.approvableIds(),
                BlueprintCommands.complete(DATA, new String[]{"revoke", "unknown", ""}));
    }

    @Test
    void approverReachNeverLeaksIntoReadPositions() {
        // The design outside the accessible set is offered exactly
        // where the permission-gated handlers can act on it...
        assertTrue(BlueprintCommands.complete(DATA, new String[]{"approve", "argutus", ""})
                .contains("keep-999xyz"));
        assertTrue(BlueprintCommands.complete(DATA, new String[]{"revoke", "unknown", ""})
                .contains("keep-999xyz"));
        // ...and nowhere a read gate applies (the 1.7.5 privacy rule).
        for (String sub : List.of("info", "share", "export", "item")) {
            assertTrue(BlueprintCommands.complete(DATA, new String[]{sub, ""})
                            .contains("cottage-abc123"),
                    sub + " still offers accessible designs");
            assertTrue(BlueprintCommands.complete(DATA, new String[]{sub, ""})
                            .stream().noneMatch("keep-999xyz"::equals),
                    sub + " must not offer a design the sender cannot open");
        }
    }

    @Test
    void prefixFilteringAppliesAtEveryPosition() {
        assertEquals(List.of("temple-def456"),
                BlueprintCommands.complete(DATA, new String[]{"info", "tem"}));
        assertEquals(List.of("public"),
                BlueprintCommands.complete(DATA, new String[]{"share", "cottage-abc123", "pu"}));
        assertEquals(List.of(),
                BlueprintCommands.complete(DATA, new String[]{"approve", "argutus", "cottage-abc123", "once", "extra"}));
    }
}
