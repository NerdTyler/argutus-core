package com.argutus.core.guide;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuideRecipientsTest {

    private static final UUID ALICE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BOB = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void addThenContains() {
        GuideRecipients recipients = new GuideRecipients();
        assertFalse(recipients.contains(ALICE));
        assertTrue(recipients.add(ALICE));
        assertTrue(recipients.contains(ALICE));
        assertFalse(recipients.contains(BOB));
        assertEquals(1, recipients.size());
    }

    @Test
    void duplicateAddReportsNotNewAndDoesNotGrow() {
        GuideRecipients recipients = new GuideRecipients();
        assertTrue(recipients.add(ALICE));
        assertFalse(recipients.add(ALICE), "second add of the same UUID is not a new handout");
        assertEquals(1, recipients.size());
    }

    @Test
    void serializeIsOneUuidPerLine() {
        GuideRecipients recipients = new GuideRecipients();
        recipients.add(ALICE);
        recipients.add(BOB);
        assertEquals(ALICE + "\n" + BOB + "\n", recipients.serialize());
        assertEquals("", new GuideRecipients().serialize());
    }

    @Test
    void parseToleratesBlankLinesAndDuplicates() {
        GuideRecipients parsed = GuideRecipients.parse(
                "\n" + ALICE + "\n\n   \n" + ALICE + "\n" + BOB + "\n");
        assertEquals(2, parsed.size());
        assertTrue(parsed.contains(ALICE));
        assertTrue(parsed.contains(BOB));
    }

    @Test
    void parseSkipsMalformedLinesWithoutLosingTheRest() {
        GuideRecipients parsed = GuideRecipients.parse(
                ALICE + "\nnot-a-uuid\n" + BOB + "\n12345\n");
        assertEquals(2, parsed.size());
        assertTrue(parsed.contains(ALICE));
        assertTrue(parsed.contains(BOB));
    }

    @Test
    void parseOfNullOrBlankIsEmpty() {
        assertEquals(0, GuideRecipients.parse(null).size());
        assertEquals(0, GuideRecipients.parse("").size());
        assertEquals(0, GuideRecipients.parse("  \n \n").size());
    }

    @Test
    void saveLoadRoundTripViaTempFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("guide-recipients.txt");
        GuideRecipients recipients = new GuideRecipients();
        recipients.add(ALICE);
        recipients.add(BOB);
        recipients.save(file);

        // On disk it really is the plain one-UUID-per-line text file.
        assertEquals(ALICE + "\n" + BOB + "\n",
                Files.readString(file, StandardCharsets.UTF_8));

        GuideRecipients loaded = GuideRecipients.load(file);
        assertEquals(2, loaded.size());
        assertTrue(loaded.contains(ALICE));
        assertTrue(loaded.contains(BOB));
        assertFalse(loaded.add(ALICE), "a loaded record still counts as already received");
    }

    @Test
    void loadOfMissingFileStartsEmpty(@TempDir Path dir) throws IOException {
        GuideRecipients loaded = GuideRecipients.load(dir.resolve("no-such-file.txt"));
        assertEquals(0, loaded.size());
        assertFalse(loaded.contains(ALICE));
    }

    @Test
    void loadToleratesAMalformedLineInTheFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("guide-recipients.txt");
        Files.writeString(file, ALICE + "\ngarbage line\n\n" + BOB + "\n",
                StandardCharsets.UTF_8);
        GuideRecipients loaded = GuideRecipients.load(file);
        assertEquals(2, loaded.size());
        assertTrue(loaded.contains(ALICE));
        assertTrue(loaded.contains(BOB));
    }
}
