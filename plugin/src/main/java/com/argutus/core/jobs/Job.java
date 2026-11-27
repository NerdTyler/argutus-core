package com.argutus.core.jobs;

import java.util.Optional;

/**
 * The six Phase 2 jobs. Jobs = income at flat rates (Phase 3 Skills owns
 * levels). Each job feeds one overflow-XP skill bucket; the bucket names are
 * the Phase 3 skill ids, so banked XP lands in the right place when the
 * skills module arrives.
 */
public enum Job {

    MINER("miner", "Miner", "mining"),
    WOODCUTTER("woodcutter", "Woodcutter", "woodcutting"),
    DIGGER("digger", "Digger", "digging"),
    FARMER("farmer", "Farmer", "farming"),
    FISHER("fisher", "Fisher", "fishing"),
    HUNTER("hunter", "Hunter", "hunting");

    private final String id;
    private final String displayName;
    private final String skillBucket;

    Job(String id, String displayName, String skillBucket) {
        this.id = id;
        this.displayName = displayName;
        this.skillBucket = skillBucket;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String skillBucket() {
        return skillBucket;
    }

    public static Optional<Job> byId(String raw) {
        if (raw == null) return Optional.empty();
        String id = raw.trim().toLowerCase();
        for (Job job : values()) {
            if (job.id.equals(id)) return Optional.of(job);
        }
        return Optional.empty();
    }
}
