package com.argutus.core.annals;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import java.io.File; import java.lang.reflect.Method; import java.nio.file.Files;
class AnnalsTest {
    @Test void appendOnlyShape() {
        for (Method m : AnnalsStore.class.getDeclaredMethods()) {
            String n = m.getName().toLowerCase();
            assertFalse(n.contains("remove") || n.contains("delete") || n.contains("edit") || n.contains("set"),
                    "append-only violated by method: " + n);
        }
    }
    @Test void appendCorrectionAndVolumes() throws Exception {
        File f = Files.createTempFile("annals", ".yml").toFile();
        f.delete();
        AnnalsStore s = new AnnalsStore(f);
        var e1 = s.append("FOUNDING", "Argutus founded.", "", false);
        assertEquals("A-0001", e1.get("id"));
        var c = s.append("CORRECTION", "It was founded at dawn, not dusk.", "A-0001", false);
        assertEquals("A-0001", c.get("corrects"));
        assertEquals(2, s.size());
        assertEquals(2, s.volume(AnnalsMath.volumeKey(System.currentTimeMillis())).size());
        AnnalsStore reloaded = new AnnalsStore(f);
        assertEquals(2, reloaded.size());
        assertEquals("Argutus founded.", reloaded.entries().get(0).get("text")); // the original stands, unrewritten
        f.delete();
    }
    @Test void idsAndVolumes() {
        assertEquals("A-0007", AnnalsMath.entryId(7));
        assertTrue(AnnalsMath.volumeKey(System.currentTimeMillis()).matches("\\d{4}-\\d{2}"));
        assertFalse(AnnalsMath.isCorrection(""));
        assertTrue(AnnalsMath.isCorrection("A-0001"));
    }
}
