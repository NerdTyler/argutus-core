package com.argutus.core.livestock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The provenance law (Phase 5 spec): provenance is created only by a
 * player breeding; nothing without provenance pays for anything;
 * slaughter additionally demands a raised adult.
 */
class ProvenanceTest {

    @Test
    void provenanceIsCreatedOnlyByAPlayerBreeding() {
        assertTrue(Provenance.breedCreatesProvenance(true));
        assertFalse(Provenance.breedCreatesProvenance(false));
    }

    @Test
    void harvestsPayOnlyOnProvenanceAnimals() {
        // Shearing, milking and egg collection share the one rule.
        assertTrue(Provenance.harvestPays(true));
        assertFalse(Provenance.harvestPays(false));
    }

    @Test
    void spawnerEggShopAndWildAnimalsPayNothing() {
        // Every non-provenance source funnels into the same false.
        assertFalse(Provenance.harvestPays(false));
        assertFalse(Provenance.slaughterPays(false, true));
        assertFalse(Provenance.raisingDue(false, true, true));
    }

    @Test
    void slaughterNeedsProvenanceAndAdulthood() {
        assertTrue(Provenance.slaughterPays(true, true));
        assertFalse(Provenance.slaughterPays(true, false)); // a newborn is worth nothing
        assertFalse(Provenance.slaughterPays(false, true));
        assertFalse(Provenance.slaughterPays(false, false));
    }

    @Test
    void raisingFallsDueOnlyForAnUnpaidProvenanceAdult() {
        assertTrue(Provenance.raisingDue(true, true, true));
        assertFalse(Provenance.raisingDue(true, true, false));  // still a baby
        assertFalse(Provenance.raisingDue(true, false, true));  // already settled
        assertFalse(Provenance.raisingDue(false, true, true));  // not ours
    }

    @Test
    void cooldownGateBoundaries() {
        assertTrue(Provenance.cooldownReady(0, 1_000, 300_000));       // never used
        assertTrue(Provenance.cooldownReady(500, 1_000, 0));           // gate disabled
        assertFalse(Provenance.cooldownReady(900, 1_000, 300_000));    // too soon
        assertTrue(Provenance.cooldownReady(700, 1_000, 300));         // exactly at the boundary
        assertTrue(Provenance.cooldownReady(100, 1_000, 300));         // long past
    }
}
