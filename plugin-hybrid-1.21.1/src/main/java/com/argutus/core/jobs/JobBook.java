package com.argutus.core.jobs;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure jobs bookkeeping (no Bukkit types): membership with the
 * anti-multiclass payout penalty, the job-change cooldown, the daily money
 * cap, and overflow-XP banking past the cap.
 *
 * Money flow: an earning action pays rate x multiplier. Up to the daily cap
 * the pay accumulates as "pending" (settled into Vault by the module on an
 * interval); past the cap the same value is banked as overflow XP in the
 * job's Phase 3 skill bucket instead. Day boundaries are evaluated against
 * caller-supplied dates so the whole lifecycle is unit-testable.
 */
public class JobBook {

    /** money = value added to pending pay; xp = value banked as overflow XP. */
    public record EarnOutcome(double money, double xp) {
    }

    public enum ChangeResult {
        OK, ALREADY_MEMBER, NOT_MEMBER, MAX_JOBS, ON_COOLDOWN
    }

    public static class PlayerData {
        private final Set<Job> jobs = EnumSet.noneOf(Job.class);
        private long lastChangeMillis;
        private LocalDate day;
        private double earnedToday;
        private double pending;
        private final Map<String, Double> bankedXp = new HashMap<>();
        private final Map<Job, Long> lifetimeActions = new EnumMap<>(Job.class);
        private final Map<Job, Double> lifetimeEarnings = new EnumMap<>(Job.class);

        public Set<Job> jobs() {
            return jobs;
        }

        public long lastChangeMillis() {
            return lastChangeMillis;
        }

        public LocalDate day() {
            return day;
        }

        public double earnedToday() {
            return earnedToday;
        }

        public double pending() {
            return pending;
        }

        public Map<String, Double> bankedXp() {
            return bankedXp;
        }

        public Map<Job, Long> lifetimeActions() {
            return lifetimeActions;
        }

        public Map<Job, Double> lifetimeEarnings() {
            return lifetimeEarnings;
        }

        /** Replaces all state (used when loading persisted data). */
        void restore(Set<Job> jobs, long lastChangeMillis, LocalDate day, double earnedToday,
                     double pending, Map<String, Double> bankedXp,
                     Map<Job, Long> lifetimeActions, Map<Job, Double> lifetimeEarnings) {
            this.jobs.clear();
            this.jobs.addAll(jobs);
            this.lastChangeMillis = lastChangeMillis;
            this.day = day;
            this.earnedToday = earnedToday;
            this.pending = pending;
            this.bankedXp.clear();
            this.bankedXp.putAll(bankedXp);
            this.lifetimeActions.clear();
            this.lifetimeActions.putAll(lifetimeActions);
            this.lifetimeEarnings.clear();
            this.lifetimeEarnings.putAll(lifetimeEarnings);
        }
    }

    private final Map<UUID, PlayerData> players = new HashMap<>();

    public PlayerData data(UUID player) {
        return players.computeIfAbsent(player, id -> new PlayerData());
    }

    public Map<UUID, PlayerData> view() {
        return players;
    }

    public void load(Map<UUID, PlayerData> loaded) {
        players.clear();
        players.putAll(loaded);
    }

    /** Loads one player's data (join-time per-player storage). */
    public void loadPlayer(UUID player, PlayerData data) {
        players.put(player, data);
    }

    /** Drops one player's data (quit-time, after it has been persisted). */
    public void evict(UUID player) {
        players.remove(player);
    }

    public boolean has(UUID player) {
        return players.containsKey(player);
    }

    // ------------------------------------------------------------- membership

    /**
     * Payout multiplier for a joined-job count, from the config list
     * (index = count - 1). Counts above the list clamp to its last entry;
     * zero jobs pays nothing.
     */
    public static double multiplier(int joinedCount, List<Double> multipliers) {
        if (joinedCount <= 0 || multipliers.isEmpty()) return 0.0;
        return multipliers.get(Math.min(joinedCount, multipliers.size()) - 1);
    }

    public ChangeResult join(UUID player, Job job, long nowMillis, int maxJobs, long cooldownMillis) {
        PlayerData data = data(player);
        if (data.jobs.contains(job)) return ChangeResult.ALREADY_MEMBER;
        if (data.jobs.size() >= maxJobs) return ChangeResult.MAX_JOBS;
        if (onCooldown(data, nowMillis, cooldownMillis)) return ChangeResult.ON_COOLDOWN;
        data.jobs.add(job);
        data.lastChangeMillis = nowMillis;
        return ChangeResult.OK;
    }

    public ChangeResult leave(UUID player, Job job, long nowMillis, long cooldownMillis) {
        PlayerData data = data(player);
        if (!data.jobs.contains(job)) return ChangeResult.NOT_MEMBER;
        if (onCooldown(data, nowMillis, cooldownMillis)) return ChangeResult.ON_COOLDOWN;
        data.jobs.remove(job);
        data.lastChangeMillis = nowMillis;
        return ChangeResult.OK;
    }

    public static boolean onCooldown(PlayerData data, long nowMillis, long cooldownMillis) {
        return cooldownRemainingMillis(data, nowMillis, cooldownMillis) > 0;
    }

    /** Milliseconds until the next job change is allowed; 0 when allowed now. */
    public static long cooldownRemainingMillis(PlayerData data, long nowMillis, long cooldownMillis) {
        if (data.lastChangeMillis <= 0 || cooldownMillis <= 0) return 0;
        long remaining = data.lastChangeMillis + cooldownMillis - nowMillis;
        return Math.max(0, remaining);
    }

    // --------------------------------------------------------------- earnings

    /**
     * Records one earning action. Does nothing (zero outcome) when the player
     * has not joined the job. Applies the day rollover first, then splits the
     * pay at the daily-cap boundary: money up to the cap, XP past it.
     */
    public EarnOutcome earn(UUID player, Job job, double baseRate, LocalDate today,
                            double dailyCap, List<Double> multipliers) {
        PlayerData data = data(player);
        rollover(data, today);
        if (!data.jobs.contains(job) || baseRate <= 0) return new EarnOutcome(0, 0);

        double amount = baseRate * multiplier(data.jobs.size(), multipliers);
        if (amount <= 0) return new EarnOutcome(0, 0);
        data.lifetimeActions.merge(job, 1L, Long::sum);

        double room = Math.max(0, dailyCap - data.earnedToday);
        double money = Math.min(amount, room);
        double xp = amount - money;
        if (money > 0) {
            data.earnedToday += money;
            data.pending += money;
            data.lifetimeEarnings.merge(job, money, Double::sum);
        }
        if (xp > 0) {
            data.bankedXp.merge(job.skillBucket(), xp, Double::sum);
        }
        return new EarnOutcome(money, xp);
    }

    /** Resets the daily counter when the stored day is not today. */
    public static void rollover(PlayerData data, LocalDate today) {
        if (data.day == null || !data.day.equals(today)) {
            data.day = today;
            data.earnedToday = 0;
        }
    }

    /** Drains the pending (earned, not yet settled) balance. Returns what was drained. */
    public double drainPending(UUID player) {
        PlayerData data = players.get(player);
        if (data == null || data.pending <= 0) return 0;
        double amount = data.pending;
        data.pending = 0;
        return amount;
    }

    /** Puts a drained amount back (used when a Vault deposit fails). */
    public void restorePending(UUID player, double amount) {
        if (amount > 0) data(player).pending += amount;
    }

    /**
     * Removes up to {@code amount} from one banked-XP bucket (used by the
     * skills module, which takes overflow over live once it is enabled -
     * the amount has been converted, so it must not also stay banked).
     * Removing at or past the balance clears the bucket.
     */
    public void removeBankedXp(UUID player, String bucket, double amount) {
        PlayerData data = players.get(player);
        if (data == null || amount <= 0) return;
        Double current = data.bankedXp().get(bucket);
        if (current == null) return;
        double remaining = current - amount;
        if (remaining <= 1e-9) {
            data.bankedXp().remove(bucket);
        } else {
            data.bankedXp().put(bucket, remaining);
        }
    }
}
