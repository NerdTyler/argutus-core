package com.argutus.core.blueprint;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StockBlueprintsTest {

    @Test
    void threeStockDesignsSeeded() {
        List<Blueprint> all = StockBlueprints.all();
        assertEquals(3, all.size());
        assertTrue(all.stream().allMatch(Blueprint::isStock));
        assertTrue(all.stream().allMatch(b -> b.sharing() == Sharing.PUBLIC));
        assertEquals(List.of("GENERIC", "SCHOOL", "JAIL"),
                all.stream().map(Blueprint::buildingType).toList());
    }

    @Test
    void typedStockDesignsPassTheirOwnRequirements() {
        for (Blueprint blueprint : StockBlueprints.all()) {
            assertTrue(BlueprintRules.missingRequirements(blueprint).isEmpty(),
                    blueprint.id() + " is missing " + BlueprintRules.missingRequirements(blueprint));
            assertFalse(BlueprintRules.validateCapture(blueprint).downgraded());
            assertFalse(blueprint.blockMap().isEmpty());
            assertFalse(blueprint.billOfMaterials().isEmpty());
        }
    }

    @Test
    void jailHasCellsAndGuardPost() {
        Blueprint jail = StockBlueprints.jail();
        assertTrue(jail.functionalPoints().containsKey("cells"));
        assertTrue(jail.functionalPoints().containsKey("guard-post"));
    }
}
