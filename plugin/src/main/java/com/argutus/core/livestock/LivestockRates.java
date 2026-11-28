package com.argutus.core.livestock;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Livestock action -> rate tables, keyed by activity then by Bukkit
 * entity type name (Phase 5 spec). String keys keep the class
 * Bukkit-free; the module fills it from config.yml, so tuning rates
 * never needs a recompile. Each activity table may carry a DEFAULT row
 * used for entity types without a row of their own - the same table
 * shape serves money rates and Farming XP rates.
 */
public class LivestockRates {

    /** The six paying husbandry activities. */
    public enum Activity {
        BREED("breed", "Breeding"),
        RAISE("raise", "Raising"),
        SHEAR("shear", "Shearing"),
        MILK("milk", "Milking"),
        EGGS("eggs", "Egg collection"),
        SLAUGHTER("slaughter", "Slaughter");

        private final String id;
        private final String displayName;

        Activity(String id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        public String id() {
            return id;
        }

        public String displayName() {
            return displayName;
        }

        public static java.util.Optional<Activity> byId(String raw) {
            if (raw == null) return java.util.Optional.empty();
            String id = raw.trim().toLowerCase();
            for (Activity activity : values()) {
                if (activity.id.equals(id)) return java.util.Optional.of(activity);
            }
            return java.util.Optional.empty();
        }
    }

    /** Row key for an activity's fallback rate. */
    public static final String DEFAULT_KEY = "DEFAULT";

    private final Map<Activity, Map<String, Double>> tables = new EnumMap<>(Activity.class);

    public void put(Activity activity, String entityKey, double rate) {
        tables.computeIfAbsent(activity, a -> new HashMap<>())
                .put(entityKey.toUpperCase(), rate);
    }

    /**
     * Rate for an activity + entity type: the entity's own row when it
     * has one, else the activity's DEFAULT row, else 0 (does not pay).
     */
    public double rate(Activity activity, String entityKey) {
        Map<String, Double> table = tables.get(activity);
        if (table == null) return 0;
        Double own = table.get(entityKey.toUpperCase());
        if (own != null) return own;
        return table.getOrDefault(DEFAULT_KEY, 0.0);
    }

    /** True when the activity pays anything at all for this entity type. */
    public boolean pays(Activity activity, String entityKey) {
        return rate(activity, entityKey) > 0;
    }

    /**
     * Payout for {@code times} repetitions of one activity in a single
     * event (e.g. N eggs taken in one pickup): the per-unit rate scaled
     * by the count, with a non-positive count paying nothing.
     */
    public double payout(Activity activity, String entityKey, int times) {
        if (times <= 0) return 0;
        return rate(activity, entityKey) * times;
    }

    /** One activity's rows (entity name -> rate), sorted by name; empty when unconfigured. */
    public Map<String, Double> table(Activity activity) {
        Map<String, Double> table = tables.get(activity);
        if (table == null) return Map.of();
        return new TreeMap<>(table);
    }
}
