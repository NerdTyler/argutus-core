package com.argutus.core.annals;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * The Annals store — APPEND-ONLY by construction: this class
 * exposes append + read, and NO edit/delete path exists (admins
 * included). Corrections are appended entries referencing the
 * original id. Persisted as annals.yml in Core's data folder.
 */
public final class AnnalsStore {

    private final File file;
    private final List<Map<String, Object>> entries = new ArrayList<>();

    public AnnalsStore(File file) { this.file = file; load(); }

    @SuppressWarnings("unchecked")
    private void load() {
        entries.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (Map<?, ?> raw : y.getMapList("entries")) {
            Map<String, Object> e = new LinkedHashMap<>();
            for (var en : raw.entrySet()) e.put(String.valueOf(en.getKey()), en.getValue());
            entries.add(e);
        }
    }

    public synchronized Map<String, Object> append(String type, String text, String correctsId, boolean backfilled) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("id", AnnalsMath.entryId(entries.size() + 1));
        e.put("ts", System.currentTimeMillis());
        e.put("volume", AnnalsMath.volumeKey(System.currentTimeMillis()));
        e.put("type", type == null ? "EVENT" : type);
        e.put("text", text == null ? "" : text);
        if (AnnalsMath.isCorrection(correctsId)) e.put("corrects", correctsId);
        if (backfilled) e.put("backfilled", true);
        entries.add(e);
        save();
        return e;
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("entries", entries);
        try { y.save(file); } catch (IOException ignored) {}
    }

    public List<Map<String, Object>> entries() { return Collections.unmodifiableList(entries); }
    public int size() { return entries.size(); }
    public List<Map<String, Object>> recent(int n) {
        int from = Math.max(0, entries.size() - n);
        return Collections.unmodifiableList(entries.subList(from, entries.size()));
    }
    public List<Map<String, Object>> volume(String key) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> e : entries) if (key.equals(e.get("volume"))) out.add(e);
        return out;
    }
}
