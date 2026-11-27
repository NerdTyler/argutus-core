package com.argutus.core.skills;

import com.argutus.core.jobs.Job;

import java.util.Optional;

/**
 * The six Phase 3 skills, 1:1 with the Phase 2 jobs. Each skill knows the
 * jobs-module banked-XP bucket that feeds it: the Phase 2 buckets are named
 * after the job activities ("digging", "hunting"), while the skills use the
 * classic names ("excavation", "combat") - this enum is the bridge, so
 * banked overflow lands in the right skill and nothing is stranded.
 */
public enum Skill {

    MINING("mining", "Mining", "mining", Job.MINER),
    WOODCUTTING("woodcutting", "Woodcutting", "woodcutting", Job.WOODCUTTER),
    EXCAVATION("excavation", "Excavation", "digging", Job.DIGGER),
    FARMING("farming", "Farming", "farming", Job.FARMER),
    FISHING("fishing", "Fishing", "fishing", Job.FISHER),
    COMBAT("combat", "Combat", "hunting", Job.HUNTER);

    private final String id;
    private final String displayName;
    private final String jobBucket;
    private final Job job;

    Skill(String id, String displayName, String jobBucket, Job job) {
        this.id = id;
        this.displayName = displayName;
        this.jobBucket = jobBucket;
        this.job = job;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    /** Key used by the jobs module's banked-XP map for this skill. */
    public String jobBucket() {
        return jobBucket;
    }

    public Job job() {
        return job;
    }

    /** Accepts the skill id and the Phase 2 bucket name ("digging" -> Excavation). */
    public static Optional<Skill> byId(String raw) {
        if (raw == null) return Optional.empty();
        String key = raw.trim().toLowerCase();
        for (Skill skill : values()) {
            if (skill.id.equals(key) || skill.jobBucket.equals(key)) return Optional.of(skill);
        }
        return Optional.empty();
    }

    /** The skill fed by a jobs banked-XP bucket name, if any. */
    public static Optional<Skill> fromBucket(String bucket) {
        return byId(bucket);
    }

    public static Skill fromJob(Job job) {
        for (Skill skill : values()) {
            if (skill.job == job) return skill;
        }
        throw new IllegalArgumentException("No skill for job " + job);
    }
}
