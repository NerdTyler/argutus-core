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
    @Test void completionsHideAdminActionsFromNonAdmins() {
        // 1.7.5 parity fix: the completer follows the CoreCommands
        // pattern - prefix-filtered, and the admin surfaces (export,
        // correct) are offered only to admins. 1.7.8 (FA-CORE-2):
        // "gui" joins "book" as a surface everyone is offered.
        assertEquals(java.util.List.of("book", "gui"), AnnalsCommands.completions(false, ""));
        assertEquals(java.util.List.of("book", "gui", "export", "correct"),
                AnnalsCommands.completions(true, ""));
        assertEquals(java.util.List.of("export"), AnnalsCommands.completions(true, "e"));
        assertEquals(java.util.List.of(), AnnalsCommands.completions(false, "e"));
        assertEquals(java.util.List.of("book"), AnnalsCommands.completions(true, "B"));
    }
    @Test void correctCompletionOffersEntryIdsToAdminsOnly() {
        // FA-CORE-3 (1.7.8): correct's handler accepts ANY entry id,
        // so the completer offers the store's ids - to admins only,
        // prefix-filtered, in store order.
        var ids = java.util.List.of("A-0001", "A-0002", "A-0010");
        assertEquals(ids, AnnalsCommands.entryIdCompletions(true, ids, ""));
        assertEquals(java.util.List.of("A-0001", "A-0002"),
                AnnalsCommands.entryIdCompletions(true, ids, "a-000"));
        assertEquals(java.util.List.of("A-0010"),
                AnnalsCommands.entryIdCompletions(true, ids, "A-0010"));
        assertEquals(java.util.List.of(),
                AnnalsCommands.entryIdCompletions(false, ids, ""));
        assertEquals(java.util.List.of(),
                AnnalsCommands.entryIdCompletions(true, ids, "B-"));
    }
    @Test void recentIsTheSharedReadQuery() throws Exception {
        // 1.7.5 parity fix: chat and the bound book both read
        // store.recent(LATEST_COUNT); pin the slice shape here.
        File f = Files.createTempFile("annals", ".yml").toFile();
        f.delete();
        AnnalsStore s = new AnnalsStore(f);
        for (int i = 1; i <= AnnalsCommands.LATEST_COUNT + 3; i++) {
            s.append("EVENT", "Entry " + i, "", false);
        }
        var latest = s.recent(AnnalsCommands.LATEST_COUNT);
        assertEquals(AnnalsCommands.LATEST_COUNT, latest.size());
        assertEquals("Entry 4", latest.get(0).get("text"));
        assertEquals("Entry " + (AnnalsCommands.LATEST_COUNT + 3),
                latest.get(latest.size() - 1).get("text"));
        f.delete();
    }
}
