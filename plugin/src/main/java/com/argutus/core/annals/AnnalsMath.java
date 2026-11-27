package com.argutus.core.annals;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * The Annals — pure helpers (Tyler 2026-11-27). The chronicle is
 * APPEND-ONLY: corrections are new entries that reference the
 * original; history is never rewritten, only annotated.
 */
public final class AnnalsMath {
    private AnnalsMath() {}
    private static final DateTimeFormatter VOL = DateTimeFormatter.ofPattern("yyyy-MM").withZone(ZoneId.of("America/Detroit"));

    /** Volumes organize by real month (config annals.volume-mode). */
    public static String volumeKey(long epochMillis) { return VOL.format(Instant.ofEpochMilli(epochMillis)); }

    /** Entry ids are sequential and stable: A-0001, A-0002, ... */
    public static String entryId(int sequence) { return String.format("A-%04d", sequence); }

    /** A correction entry references its original — the original stays, untouched. */
    public static boolean isCorrection(String correctsId) { return correctsId != null && !correctsId.isBlank(); }
}
