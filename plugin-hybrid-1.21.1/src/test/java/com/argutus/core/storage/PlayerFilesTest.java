package com.argutus.core.storage;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The per-player document lifecycle the cross-server design rests on:
 * fresh read from disk on load, writes only for loaded players, and one
 * player's file never disturbing another's.
 */
class PlayerFilesTest {

    private PlayerFiles store(Path dir) {
        return new PlayerFiles(dir.toFile(), Logger.getLogger("test"));
    }

    @Test
    void missingPlayerLoadsEmptyAndIsNotWrittenUntilSaved(@TempDir Path dir) {
        PlayerFiles files = store(dir);
        UUID id = UUID.randomUUID();

        assertFalse(files.exists(id));
        assertFalse(files.load(id));
        assertTrue(files.isLoaded(id));
        assertFalse(files.exists(id), "load alone must not create the file");

        files.data(id).set("skills.mining", 42.0);
        files.save(id);

        assertTrue(files.exists(id));
    }

    @Test
    void loadRereadsFromDiskSoAnotherWritersChangesAreSeen(@TempDir Path dir) throws Exception {
        PlayerFiles files = store(dir);
        UUID id = UUID.randomUUID();

        files.load(id);
        files.data(id).set("jobs.earned-today", 10.0);
        files.save(id);

        // Simulate the other server updating the shared file meanwhile.
        File onDisk = files.fileFor(id);
        YamlConfiguration external = YamlConfiguration.loadConfiguration(onDisk);
        external.set("jobs.earned-today", 99.0);
        external.save(onDisk);

        files.load(id);
        assertEquals(99.0, files.data(id).getDouble("jobs.earned-today"), 1e-9);
    }

    @Test
    void savingOnePlayerNeverTouchesAnother(@TempDir Path dir) {
        PlayerFiles files = store(dir);
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        files.load(a);
        files.data(a).set("skills.mining", 1.0);
        files.save(a);

        assertTrue(files.exists(a));
        assertFalse(files.exists(b));
        assertFalse(files.isLoaded(b));
    }

    @Test
    void sectionsOwnedByDifferentModulesCoexistInOneDocument(@TempDir Path dir) {
        PlayerFiles files = store(dir);
        UUID id = UUID.randomUUID();

        files.load(id);
        YamlConfiguration yaml = files.data(id);
        yaml.set("skills", null);
        yaml.createSection("skills").set("mining", 959.0);
        yaml.set("jobs", null);
        yaml.createSection("jobs").set("earned-today", 12.5);
        files.save(id);

        PlayerFiles reread = store(dir);
        reread.load(id);
        assertEquals(959.0, reread.data(id).getDouble("skills.mining"), 1e-9);
        assertEquals(12.5, reread.data(id).getDouble("jobs.earned-today"), 1e-9);
    }
}
