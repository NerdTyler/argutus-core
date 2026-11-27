package com.argutus.core.blueprint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tyler's permission rule, as data plus pure predicates.
 *
 * NPC builders may only build designs a faction's leadership has
 * approved. An approval is recorded against the blueprint's checksum
 * AT APPROVAL TIME: if the design changes afterwards (its checksum
 * changes), the approval is stale and the blueprint goes back to
 * pending until it is approved again. Revoking an approval removes
 * eligibility for future builds; builds already in progress are
 * unaffected, because eligibility is only ever evaluated at build
 * start.
 *
 * Category policies are a faction-wide shortcut per building type:
 * ON pre-approves the category (non-private designs still need the
 * sharing/access side to pass), OFF vetoes the category outright,
 * even over a per-blueprint approval.
 *
 * The ledger is append-only: every approval ever recorded stays in
 * it, including ones later revoked or gone stale.
 */
public final class ApprovalBook {

    /** How far one approval reaches. */
    public enum Scope {
        /** Approves the next single build of this blueprint. */
        ONE_BUILD,
        /** Approves this blueprint for the faction's library until revoked. */
        LIBRARY,
        /** Recorded alongside a category policy change for this type. */
        CATEGORY
    }

    /** One recorded approval. {@code checksum} is the design's seal when approved. */
    public record Approval(String factionId, String blueprintId, Scope scope,
                           String by, long when, String checksum) {
    }

    private final Map<String, Map<String, Approval>> approvals = new LinkedHashMap<>();
    private final Map<String, Map<String, Boolean>> categoryPolicies = new LinkedHashMap<>();
    private final List<Approval> ledger = new ArrayList<>();

    // ------------------------------------------------------------ recording

    /** Records an approval (current state + the append-only ledger). */
    public void recordApproval(Approval approval) {
        approvals.computeIfAbsent(approval.factionId(), k -> new LinkedHashMap<>())
                .put(approval.blueprintId(), approval);
        ledger.add(approval);
    }

    /**
     * Revokes a faction's approval of a blueprint: future builds lose
     * eligibility. The ledger keeps the original approval entry (it is
     * append-only history). Returns true when an approval existed.
     */
    public boolean revoke(String factionId, String blueprintId) {
        Map<String, Approval> byBlueprint = approvals.get(factionId);
        if (byBlueprint == null) return false;
        return byBlueprint.remove(blueprintId) != null;
    }

    public void setCategoryPolicy(String factionId, String buildingType, boolean allowed) {
        categoryPolicies.computeIfAbsent(factionId, k -> new LinkedHashMap<>())
                .put(buildingType.toUpperCase(), allowed);
    }

    /** The faction's policy for a type: TRUE on, FALSE off, null unset. */
    public Boolean categoryPolicy(String factionId, String buildingType) {
        Map<String, Boolean> byType = categoryPolicies.get(factionId);
        return byType == null ? null : byType.get(buildingType.toUpperCase());
    }

    // ------------------------------------------------------------ predicates

    /** The role gate: who may approve designs for a faction. */
    public static boolean canApprove(boolean isLeader, boolean isRegent,
                                     boolean hasBuildAuthorityRole) {
        return isLeader || isRegent || hasBuildAuthorityRole;
    }

    /**
     * May NPC builders of this faction build this blueprint right now?
     *
     * True when the design is stock, or the faction holds an approval
     * whose checksum still matches the design's CURRENT checksum, or
     * the faction's category policy for the type is ON and the design
     * is not PRIVATE. A category policy of OFF vetoes everything.
     * (Sharing/access for a faction build is implied by leadership's
     * approval; the player-level predicate is BlueprintRules.canAccess.)
     */
    public boolean isEligibleForNpcBuild(Blueprint blueprint, String factionId) {
        Boolean policy = categoryPolicy(factionId, blueprint.buildingType());
        if (Boolean.FALSE.equals(policy)) return false;
        if (blueprint.isStock()) return true;
        Approval approval = approvalFor(factionId, blueprint.id());
        if (approval != null && approval.checksum().equals(blueprint.checksum())) return true;
        return Boolean.TRUE.equals(policy) && blueprint.sharing() != Sharing.PRIVATE;
    }

    /** The faction's current approval of a blueprint, or null. */
    public Approval approvalFor(String factionId, String blueprintId) {
        Map<String, Approval> byBlueprint = approvals.get(factionId);
        return byBlueprint == null ? null : byBlueprint.get(blueprintId);
    }

    /** True when an approval exists but the design has changed since. */
    public boolean isStale(Blueprint blueprint, String factionId) {
        Approval approval = approvalFor(factionId, blueprint.id());
        return approval != null && !approval.checksum().equals(blueprint.checksum());
    }

    // ------------------------------------------------------------ store views

    public Map<String, Map<String, Approval>> approvals() {
        return approvals;
    }

    public Map<String, Map<String, Boolean>> categoryPolicies() {
        return categoryPolicies;
    }

    /** Append-only approval history, oldest first. */
    public List<Approval> ledger() {
        return List.copyOf(ledger);
    }

    /** Store load path: restores current approval state without touching the ledger. */
    void recordApprovalSilently(Approval approval) {
        approvals.computeIfAbsent(approval.factionId(), k -> new LinkedHashMap<>())
                .put(approval.blueprintId(), approval);
    }

    /** Ledger append used by the store on load (history, not a new approval). */
    void restoreLedgerEntry(Approval approval) {
        ledger.add(approval);
    }
}
