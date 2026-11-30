package com.argutus.core.blueprint;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlueprintRulesTest {

    private static final UUID AUTHOR = UUID.randomUUID();
    private static final UUID MEMBER = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();

    private static Blueprint design(Sharing sharing, Map<String, String> points, String type) {
        return new Blueprint("d-1", "Design", "Tyler", AUTHOR.toString(), type,
                List.of("0,0,0,STONE"), points, sharing, null);
    }

    // ------------------------------------------------------------ capture validation

    @Test
    void prisonWithoutPointsDowngradesToGeneric() {
        BlueprintRules.Validation result = BlueprintRules.validateCapture(
                design(Sharing.PRIVATE, Map.of(), "PRISON"));
        assertTrue(result.downgraded());
        assertEquals("GENERIC", result.blueprint().buildingType());
        assertTrue(result.note().contains("cells"));
        assertTrue(result.note().contains("guard-post"));
        assertEquals(result.note(), result.blueprint().note());
    }

    @Test
    void prisonMissingOnePointDowngradesAndNamesIt() {
        BlueprintRules.Validation result = BlueprintRules.validateCapture(
                design(Sharing.PRIVATE, Map.of("cells", "1,1,1"), "PRISON"));
        assertTrue(result.downgraded());
        assertTrue(result.note().contains("guard-post"));
        assertFalse(result.note().contains("cells,"));
    }

    @Test
    void completeSchoolStaysSchool() {
        BlueprintRules.Validation result = BlueprintRules.validateCapture(
                design(Sharing.PRIVATE, Map.of("classroom", "1,1,1"), "SCHOOL"));
        assertFalse(result.downgraded());
        assertEquals("SCHOOL", result.blueprint().buildingType());
    }

    @Test
    void templeNeedsAnAltar() {
        assertEquals(Set.of("altar"), BlueprintRules.missingRequirements(
                design(Sharing.PRIVATE, Map.of(), "TEMPLE")));
        assertTrue(BlueprintRules.validateCapture(
                design(Sharing.PRIVATE, Map.of(), "TEMPLE")).downgraded());
    }

    @Test
    void genericRequiresNothing() {
        BlueprintRules.Validation result = BlueprintRules.validateCapture(
                design(Sharing.PRIVATE, Map.of(), "GENERIC"));
        assertFalse(result.downgraded());
        assertEquals("GENERIC", result.blueprint().buildingType());
    }

    @Test
    void downgradeKeepsDesignAndAuthorship() {
        Blueprint original = design(Sharing.FACTION, Map.of(), "SCHOOL");
        Blueprint downgraded = BlueprintRules.validateCapture(original).blueprint();
        assertEquals(original.blockMap(), downgraded.blockMap());
        assertEquals(original.authorUuid(), downgraded.authorUuid());
        assertEquals(original.id(), downgraded.id());
        assertEquals(Sharing.FACTION, downgraded.sharing());
    }

    // ------------------------------------------------------------ access

    @Test
    void authorCanAlwaysAccess() {
        assertTrue(BlueprintRules.canAccess(AUTHOR,
                design(Sharing.PRIVATE, Map.of(), "GENERIC"), Set.of(), Set.of()));
    }

    @Test
    void privateDeniesEveryoneElse() {
        assertFalse(BlueprintRules.canAccess(STRANGER,
                design(Sharing.PRIVATE, Map.of(), "GENERIC"), Set.of(STRANGER), Set.of()));
    }

    @Test
    void factionSharingAdmitsMembersOnly() {
        Blueprint blueprint = design(Sharing.FACTION, Map.of(), "GENERIC");
        assertTrue(BlueprintRules.canAccess(MEMBER, blueprint, Set.of(MEMBER, AUTHOR), Set.of()));
        assertFalse(BlueprintRules.canAccess(STRANGER, blueprint, Set.of(MEMBER), Set.of()));
    }

    @Test
    void publicAdmitsEveryone() {
        assertTrue(BlueprintRules.canAccess(STRANGER,
                design(Sharing.PUBLIC, Map.of(), "GENERIC"), Set.of(), Set.of()));
    }

    @Test
    void stockIsAccessibleToEveryone() {
        assertTrue(BlueprintRules.canAccess(STRANGER, StockBlueprints.jail(), Set.of(), Set.of()));
    }

    @Test
    void redemptionGrantsAccessEvenWhenPrivate() {
        Blueprint blueprint = design(Sharing.PRIVATE, Map.of(), "GENERIC");
        assertTrue(BlueprintRules.canAccess(STRANGER, blueprint, Set.of(), Set.of("d-1")));
        assertFalse(BlueprintRules.canAccess(STRANGER, blueprint, Set.of(), Set.of("other")));
    }

    // ------------------------------------------------------------ single-token rule

    /**
     * The 1.7.6 parity mop-up (re-audit NEW-2): the GUI's chat
     * prompts validate point names, capture types/names and faction
     * keys against the single-token shape the text leg reads, via
     * BlueprintRules.tokenProblem. One word passes; anything the
     * text commands could never produce or address is refused.
     */
    @Test
    void singleTokensPassTheTokenRule() {
        assertNull(BlueprintRules.tokenProblem("cells"));
        assertNull(BlueprintRules.tokenProblem("guard-post"));
        assertNull(BlueprintRules.tokenProblem("PRISON"));
        assertNull(BlueprintRules.tokenProblem("my-faction_2"));
    }

    @Test
    void blankAndSpacedValuesFailTheTokenRule() {
        assertTrue(BlueprintRules.tokenProblem(null) != null);
        assertTrue(BlueprintRules.tokenProblem("") != null);
        assertTrue(BlueprintRules.tokenProblem("   ") != null);
        assertTrue(BlueprintRules.tokenProblem("two words") != null);
        assertTrue(BlueprintRules.tokenProblem("tab\tname") != null);
        assertTrue(BlueprintRules.tokenProblem(" leading") != null);
        assertTrue(BlueprintRules.tokenProblem("trailing ") != null);
    }
}
