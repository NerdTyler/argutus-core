package com.argutus.core.blueprint;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlueprintStoreTest {

    private static final Logger LOGGER = Logger.getLogger("test");

    @Test
    void roundTripThroughYaml(@TempDir File dir) {
        File file = new File(dir, "blueprints/library.yml");
        Blueprint blueprint = new Blueprint("keep-1", "Keep", "Tyler", "uuid-tyler", "SCHOOL",
                List.of("0,0,0,STONE", "1,0,0,STONE"),
                Map.of("classroom", "0,0,0"), Sharing.FACTION, "a note");
        UUID player = UUID.randomUUID();

        BlueprintStore store = new BlueprintStore(file, LOGGER);
        store.put(blueprint);
        store.approvals().recordApproval(new ApprovalBook.Approval(
                "argutus", "keep-1", ApprovalBook.Scope.LIBRARY, "Leader", 42L,
                blueprint.checksum()));
        store.approvals().setCategoryPolicy("argutus", "TEMPLE", false);
        assertTrue(store.redeem(player, "keep-1"));
        assertFalse(store.redeem(player, "keep-1")); // idempotent
        store.save();

        BlueprintStore loaded = new BlueprintStore(file, LOGGER);
        loaded.load();
        Blueprint back = loaded.byId("keep-1");
        assertEquals(blueprint.name(), back.name());
        assertEquals(blueprint.authorName(), back.authorName());
        assertEquals(blueprint.buildingType(), back.buildingType());
        assertEquals(blueprint.blockMap(), back.blockMap());
        assertEquals(blueprint.functionalPoints(), back.functionalPoints());
        assertEquals(blueprint.sharing(), back.sharing());
        assertEquals(blueprint.note(), back.note());
        assertEquals(blueprint.checksum(), back.checksum());

        assertTrue(loaded.approvals().isEligibleForNpcBuild(back, "argutus"));
        assertEquals(Boolean.FALSE, loaded.approvals().categoryPolicy("argutus", "TEMPLE"));
        assertEquals(1, loaded.approvals().ledger().size());
        assertEquals(42L, loaded.approvals().ledger().get(0).when());
        assertEquals(Set.of("keep-1"), loaded.redeemedBy(player));
        assertEquals(back, loaded.find("keep")); // find falls back to name, case-insensitive
    }

    @Test
    void missingFileLoadsEmpty(@TempDir File dir) {
        BlueprintStore store = new BlueprintStore(new File(dir, "nope.yml"), LOGGER);
        store.load();
        assertEquals(0, store.size());
        assertTrue(store.all().isEmpty());
    }
}
