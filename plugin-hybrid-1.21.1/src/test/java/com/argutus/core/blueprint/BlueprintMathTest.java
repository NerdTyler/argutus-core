package com.argutus.core.blueprint;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlueprintMathTest {

    private static Blueprint sample() {
        return new Blueprint("hut-1", "Hut", "Tyler", "uuid-tyler", "GENERIC",
                List.of("0,0,0,STONE", "1,0,0,STONE", "0,1,0,OAK_PLANKS", "0,0,1,STONE"),
                Map.of("door", "0,1,0"), Sharing.PRIVATE, null);
    }

    @Test
    void billCountsEachMaterial() {
        assertEquals(Map.of("STONE", 3, "OAK_PLANKS", 1),
                BlueprintMath.billOfMaterials(sample().blockMap()));
        assertEquals(sample().billOfMaterials(), BlueprintMath.billOfMaterials(sample().blockMap()));
    }

    @Test
    void paletteIsTheSortedMaterialSet() {
        assertEquals(List.of("OAK_PLANKS", "STONE"), BlueprintMath.palette(sample().blockMap()));
    }

    @Test
    void footprintIsBoundingBox() {
        int[] footprint = BlueprintMath.footprint(sample().blockMap());
        assertEquals(2, footprint[0]); // width x: 0..1
        assertEquals(2, footprint[1]); // depth z: 0..1
        assertEquals(2, footprint[2]); // height y: 0..1
    }

    @Test
    void footprintOfEmptyMapIsZero() {
        assertEquals(List.of(0, 0, 0),
                java.util.Arrays.stream(BlueprintMath.footprint(List.of())).boxed().toList());
    }

    @Test
    void malformedEntriesAreSkipped() {
        Map<String, Integer> bill = BlueprintMath.billOfMaterials(
                List.of("garbage", "1,2,STONE", "0,0,0,STONE", "x,y,z,DIRT"));
        assertEquals(Map.of("STONE", 1), bill);
    }

    @Test
    void checksumIsStableAndOrderInsensitive() {
        Blueprint reordered = new Blueprint("hut-1", "Hut", "Tyler", "uuid-tyler", "GENERIC",
                List.of("0,0,1,STONE", "0,1,0,OAK_PLANKS", "1,0,0,STONE", "0,0,0,STONE"),
                Map.of("door", "0,1,0"), Sharing.PUBLIC, "a note");
        assertEquals(sample().checksum(), reordered.checksum());
        assertTrue(BlueprintMath.verify(sample(), sample().checksum()));
    }

    @Test
    void tamperedAuthorBreaksTheSeal() {
        Blueprint forged = new Blueprint("hut-1", "Hut", "Mallory", "uuid-mallory", "GENERIC",
                sample().blockMap(), sample().functionalPoints(), Sharing.PRIVATE, null);
        assertNotEquals(sample().checksum(), forged.checksum());
        assertFalse(BlueprintMath.verify(forged, sample().checksum()));
    }

    @Test
    void tamperedBlocksBreakTheSeal() {
        Blueprint edited = new Blueprint("hut-1", "Hut", "Tyler", "uuid-tyler", "GENERIC",
                List.of("0,0,0,GOLD_BLOCK"), sample().functionalPoints(), Sharing.PRIVATE, null);
        assertFalse(BlueprintMath.verify(edited, sample().checksum()));
    }

    @Test
    void shareCodeIsEightStableChars() {
        String code = BlueprintMath.shareCode(sample());
        assertEquals(8, code.length());
        assertEquals(code, BlueprintMath.shareCode(sample()));
    }

    @Test
    void royaltyIsRateTimesCostRoundedToCents() {
        assertEquals(10.0, BlueprintMath.royaltyDue(sample(), 200.0, 0.05));
        assertEquals(3.33, BlueprintMath.royaltyDue(sample(), 66.66, 0.05));
        assertEquals(0.0, BlueprintMath.royaltyDue(sample(), 0.0, 0.05));
        assertEquals(0.0, BlueprintMath.royaltyDue(sample(), -50.0, 0.05));
    }

    @Test
    void stockBlueprintsEarnNoRoyalty() {
        assertEquals(0.0, BlueprintMath.royaltyDue(StockBlueprints.cottage(), 1000.0, 0.05));
    }
}
