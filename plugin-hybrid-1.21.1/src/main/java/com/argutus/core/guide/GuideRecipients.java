package com.argutus.core.guide;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The persistent record of who has already received the guide book via
 * the join gift: a set of player UUIDs backed by guide-recipients.txt in
 * the plugin data folder, one UUID per line. Pure java.nio + java.util -
 * no Bukkit types - so the parsing tolerance and the save/load round
 * trip unit-test without a server.
 *
 * Loading is forgiving on purpose: blank lines and duplicates are
 * ignored, and a line that is not a UUID is skipped rather than failing
 * the whole load - a hand-edited file should never cost every player
 * their "already received" record.
 */
public final class GuideRecipients {

    private final Set<UUID> recipients = new LinkedHashSet<>();

    /** True when this player has already been handed the join-gift book. */
    public boolean contains(UUID playerId) {
        return recipients.contains(playerId);
    }

    /**
     * Records a handout. Returns true when the UUID was newly added
     * (this is the player's one join-gift copy), false when they were
     * already on record.
     */
    public boolean add(UUID playerId) {
        return recipients.add(playerId);
    }

    /** How many players are on record. */
    public int size() {
        return recipients.size();
    }

    // -------------------------------------------------------------- text form

    /** Serializes to the on-disk form: one UUID per line, insertion order. */
    public String serialize() {
        StringBuilder out = new StringBuilder();
        for (UUID id : recipients) {
            out.append(id).append('\n');
        }
        return out.toString();
    }

    /**
     * Parses the on-disk form. Blank lines and duplicates are ignored;
     * lines that are not UUIDs are skipped, never fatal. Null yields an
     * empty set.
     */
    public static GuideRecipients parse(String rawText) {
        GuideRecipients parsed = new GuideRecipients();
        if (rawText == null) return parsed;
        for (String line : rawText.split("\\R", -1)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            try {
                parsed.recipients.add(UUID.fromString(trimmed));
            } catch (IllegalArgumentException ignored) {
                // Malformed line: skip it, keep everyone else's record.
            }
        }
        return parsed;
    }

    // -------------------------------------------------------------- file form

    /**
     * Loads the recipients file. A missing file is not an error: it just
     * means nobody is on record yet (everyone gets their one copy).
     */
    public static GuideRecipients load(Path file) throws IOException {
        if (!Files.exists(file)) return new GuideRecipients();
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    /**
     * Saves the recipients file, via a temp file + move so a crash
     * mid-save cannot truncate the only copy of the record.
     */
    public void save(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, serialize(), StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException atomicMoveUnsupported) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
