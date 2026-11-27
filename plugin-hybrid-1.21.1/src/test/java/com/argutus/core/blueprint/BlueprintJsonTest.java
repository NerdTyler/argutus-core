package com.argutus.core.blueprint;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlueprintJsonTest {

    private static Blueprint sample() {
        return new Blueprint("tower-9", "Watch \"Tower\"", "Tyler", "uuid-tyler", "SCHOOL",
                List.of("0,0,0,STONE_BRICKS", "1,0,0,STONE_BRICKS", "0,1,0,OAK_PLANKS"),
                Map.of("classroom", "0,1,0"), Sharing.FACTION, "line one\nline two");
    }

    @Test
    void roundTripPreservesEverythingAndSeal() {
        String json = BlueprintJson.toJson(sample());
        BlueprintJson.Parsed parsed = BlueprintJson.parse(json);
        assertTrue(parsed.sealIntact());
        Blueprint back = parsed.blueprint();
        assertEquals(sample().id(), back.id());
        assertEquals(sample().name(), back.name());
        assertEquals(sample().authorName(), back.authorName());
        assertEquals(sample().authorUuid(), back.authorUuid());
        assertEquals(sample().buildingType(), back.buildingType());
        assertEquals(sample().blockMap(), back.blockMap());
        assertEquals(sample().functionalPoints(), back.functionalPoints());
        assertEquals(sample().sharing(), back.sharing());
        assertEquals(sample().note(), back.note());
        assertEquals(sample().checksum(), back.checksum());
    }

    @Test
    void tamperedAuthorBreaksSeal() {
        String json = BlueprintJson.toJson(sample()).replace("\"Tyler\"", "\"Mallory\"");
        BlueprintJson.Parsed parsed = BlueprintJson.parse(json);
        assertEquals("Mallory", parsed.blueprint().authorName());
        assertFalse(parsed.sealIntact());
    }

    @Test
    void tamperedBlocksBreakSeal() {
        String json = BlueprintJson.toJson(sample()).replace("OAK_PLANKS", "GOLD_BLOCK");
        assertFalse(BlueprintJson.parse(json).sealIntact());
    }

    @Test
    void tamperedChecksumBreaksSeal() {
        Blueprint sample = sample();
        String json = BlueprintJson.toJson(sample)
                .replace(sample.checksum(), "0".repeat(64));
        assertFalse(BlueprintJson.parse(json).sealIntact());
    }

    @Test
    void malformedFilesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> BlueprintJson.parse("not json"));
        assertThrows(IllegalArgumentException.class, () -> BlueprintJson.parse("{}"));
        assertThrows(IllegalArgumentException.class,
                () -> BlueprintJson.parse("{\"id\": \"x\"}")); // missing name/author
    }

    @Test
    void unsupportedFormatIsRejected() {
        String json = BlueprintJson.toJson(sample()).replace("\"format\": 1", "\"format\": 99");
        assertThrows(IllegalArgumentException.class, () -> BlueprintJson.parse(json));
    }
}
