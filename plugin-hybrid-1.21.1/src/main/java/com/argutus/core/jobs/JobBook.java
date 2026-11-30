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
 * anti-multiclass payout penalty, the daily money cap, and overflow-XP
 * banking past the cap.
 *
 * Membership changes follow Tyler's 2026-11-28 ruling, which supersedes
 * the original rolling 24h change cooldown: a player who has never
 * committed a job set is in INITIAL SELECTION and may join/leave/swap
 * freely (up to the max-jobs cap) until the selection is committed -
 * explicitly via confirm, or implicitly the first time they earn from a
 * job. After that, any membership change (swap, add into an empty slot,
 * or drop) consumes the player's ONE change for that day; the day is the
 * caller's Detroit date, the same boundary as the daily money cap.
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
        OK, ALREADY_MEMBER, NOT_MEMBER, MAX_JOBS, SWAP_USED
    }

    /** The shape of a job-set difference, for per-change application. */
    public enum ChangeShape {
        NONE, JOIN, LEAVE, SWAP, MULTIPLE
    }

    /**
     * A classified set difference: for JOIN, {@code joined} is the one
     * added job; for LEAVE, {@code left} is the one removed job; for
     * SWAP both are set; for NONE and MULTIPLE both are null.
     */
    public record SetChange(ChangeShape shape, Job joined, Job left) {
    }

    /**
     * Classifies the difference between a live job set and a target
     * set. Since the 1.7.5 parity fix the /jobs GUI and the /jobs text
     * commands share ONE membership rule - the per-change rule of
     * {@link #join}/{@link #leave}/{@link #swap} - and the GUI uses
     * this classifier to turn an edited pick set into the single
     * change the rule allows (or MULTIPLE, which it refuses).
     */
    public static SetChange classifyChange(Set<Job> current, Set<Job> target) {
        Set<Job> added = EnumSet.noneOf(Job.class);
        added.addAll(target);
        added.removeAll(current);
        Set<Job> removed = EnumSet.noneOf(Job.class);
        removed.addAll(current);
        removed.removeAll(target);
        if (added.isEmpty() && removed.isEmpty()) {
            return new SetChange(ChangeShape.NONE, null, null);
        }
        if (added.size() == 1 && removed.isEmpty()) {
            return new SetChange(ChangeShape.JOIN, added.iterator().next(), null);
        }
        if (removed.size() == 1 && added.isEmpty()) {
            return new SetChange(ChangeShape.LEAVE, null, removed.iterator().next());
        }
        if (added.size() == 1 && removed.size() == 1) {
            return new SetChange(ChangeShape.SWAP,
                    added.iterator().next(), removed.iterator().next());
        }
        return new SetChange(ChangeShape.MULTIPLE, null, null);
    }

    public static class PlayerData {
        private final Set<Job> jobs = EnumSet.noneOf(Job.class);
        private boolean selectionCommitted;
        private LocalDate lastSwapDate;
        private LocalDate day;
        private double earnedToday;
        private double pending;
        private final Map<String, Double> bankedXp = new HashMap<>();
        private final Map<Job, Long> lifetimeActions = new EnumMap<>(Job.class);
        private final Map<Job, Double> lifetimeEarnings = new EnumMap<>(Job.class);

        public Set<Job> jobs() {
            return jobs;
        }

        /** True once the initial all-at-once selection has been committed. */
        public boolean selectionCommitted() {
            return selectionCommitted;
        }

        /** Detroit date of the last post-initial membership change, or null. */
        public LocalDate lastSwapDate() {
            return lastSwapDate;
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
        void restore(Set<Job> jobs, boolean selectionCommitted, LocalDate lastSwapDate,
                     LocalDate day, double earnedToday,
                     double pending, Map<String, Double> bankedXp,
                     Map<Job, Long> lifetimeActions, Map<Job, Double> lifetimeEarnings) {
            this.jobs.clear();
            this.jobs.addAll(jobs);
            this.selectionCommitted = selectionCommitted;
            this.lastSwapDate = lastSwapDate;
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

    /**
     * True while the player is still in their initial all-at-once
     * selection: membership changes are free and consume nothing.
     */
    public static boolean inInitialSelection(PlayerData data) {
        return !data.selectionCommitted;
    }

    /** True when the player may still make a membership change today. */
    public static boolean swapAvailable(PlayerData data, LocalDate today) {
        return data.lastSwapDate == null || data.lastSwapDate.isBefore(today);
    }

    private static void consumeSwap(PlayerData data, LocalDate today) {
        data.lastSwapDate = today;
    }

    /**
     * Commits the initial selection (the GUI Confirm button / /jobs
     * confirm). Returns true when this call closed an open selection.
     * Committing never consumes the daily swap.
     */
    public boolean confirmSelection(UUID player) {
        PlayerData data = data(player);
        if (data.selectionCommitted) return false;
        data.selectionCommitted = true;
        return true;
    }

    public ChangeResult join(UUID player, Job job, LocalDate today, int maxJobs) {
        PlayerData data = data(player);
        if (data.jobs.contains(job)) return ChangeResult.ALREADY_MEMBER;
        if (data.jobs.size() >= maxJobs) return ChangeResult.MAX_JOBS;
        if (!data.selectionCommitted) {
            // Initial selection: free, and does not consume the daily swap.
            data.jobs.add(job);
            return ChangeResult.OK;
        }
        if (!swapAvailable(data, today)) return ChangeResult.SWAP_USED;
        data.jobs.add(job);
        consumeSwap(data, today);
        return ChangeResult.OK;
    }

    public ChangeResult leave(UUID player, Job job, LocalDate today) {
        PlayerData data = data(player);
        if (!data.jobs.contains(job)) return ChangeResult.NOT_MEMBER;
        if (!data.selectionCommitted) {
            data.jobs.remove(job);
            return ChangeResult.OK;
        }
        if (!swapAvailable(data, today)) return ChangeResult.SWAP_USED;
        data.jobs.remove(job);
        consumeSwap(data, today);
        return ChangeResult.OK;
    }

    /** Swaps one held job for a new one as a single change. */
    public ChangeResult swap(UUID player, Job oldJob, Job newJob, LocalDate today) {
        PlayerData data = data(player);
        if (!data.jobs.contains(oldJob)) return ChangeResult.NOT_MEMBER;
        if (data.jobs.contains(newJob)) return ChangeResult.ALREADY_MEMBER;
        if (!data.selectionCommitted) {
            data.jobs.remove(oldJob);
            data.jobs.add(newJob);
            return ChangeResult.OK;
        }
        if (!swapAvailable(data, today)) return ChangeResult.SWAP_USED;
        data.jobs.remove(oldJob);
        data.jobs.add(newJob);
        consumeSwap(data, today);
        return ChangeResult.OK;
    }

    /**
     * Applies a whole job set at once. During initial selection this is
     * the commit itself: free, and it closes the selection. After that,
     * an unchanged set is a no-op (free); a different set is the day's
     * one change.
     *
     * @deprecated Since 1.7.5 the /jobs GUI no longer calls this: the
     * interface-parity fix unified the GUI and the text commands on
     * the per-change rule ({@link #join}/{@link #leave}/{@link #swap},
     * classified by {@link #classifyChange}), so a whole-set edit can
     * no longer ride on one daily change. Retained only for API
     * compatibility with any existing caller.
     *
     * <p>Retention re-verified in the 1.7.13 code-quality pass: a
     * workspace-wide grep (all *.java, plus all file types across the
     * twelve sibling plugin repos) finds NO production caller - only
     * this definition and JobBookTest. It stays anyway: it is public
     * API on a module the suite consumes reflectively by name (the
     * CoreHook pattern), its tests pin the superseded whole-set rule
     * as the record of why the per-change rule exists, and deleting
     * it would drop the suite below its test-count floor for zero
     * runtime gain.
     */
    public ChangeResult selectJobs(UUID player, Set<Job> selection, LocalDate today, int maxJobs) {
        PlayerData data = data(player);
        if (selection.size() > maxJobs) return ChangeResult.MAX_JOBS;
        if (!data.selectionCommitted) {
            data.jobs.clear();
            data.jobs.addAll(selection);
            data.selectionCommitted = true;
            return ChangeResult.OK;
        }
        if (data.jobs.equals(selection)) return ChangeResult.OK;
        if (!swapAvailable(data, today)) return ChangeResult.SWAP_USED;
        data.jobs.clear();
        data.jobs.addAll(selection);
        consumeSwap(data, today);
        return ChangeResult.OK;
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

        // First paid work commits the initial selection: from here on,
        // membership changes are the one-swap-per-day rule.
        data.selectionCommitted = true;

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
