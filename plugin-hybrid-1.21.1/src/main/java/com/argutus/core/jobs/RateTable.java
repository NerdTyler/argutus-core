package com.argutus.core.jobs;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Action -> rate tables, keyed by job then by Bukkit enum name (material,
 * entity type). String keys keep the class Bukkit-free; the module fills it
 * from config.yml, so tuning rates never needs a recompile.
 */
public class RateTable {

    private final Map<Job, Map<String, Double>> tables = new EnumMap<>(Job.class);

    public void put(Job job, String key, double rate) {
        tables.computeIfAbsent(job, j -> new HashMap<>()).put(key.toUpperCase(), rate);
    }

    /** The job that pays for this key, if any. Tables are disjoint by design. */
    public Optional<Job> jobFor(String key) {
        for (Map.Entry<Job, Map<String, Double>> entry : tables.entrySet()) {
            if (entry.getValue().containsKey(key.toUpperCase())) return Optional.of(entry.getKey());
        }
        return Optional.empty();
    }

    public boolean pays(Job job, String key) {
        Map<String, Double> table = tables.get(job);
        return table != null && table.containsKey(key.toUpperCase());
    }

    /** Rate for a job + key; 0 when the action does not pay. */
    public double rate(Job job, String key) {
        Map<String, Double> table = tables.get(job);
        if (table == null) return 0;
        return table.getOrDefault(key.toUpperCase(), 0.0);
    }

    /** Union of keys across the given jobs' tables (used to bound the placed-block tracker). */
    public boolean paysAnyOf(String key, Job... jobs) {
        for (Job job : jobs) {
            if (pays(job, key)) return true;
        }
        return false;
    }
}
