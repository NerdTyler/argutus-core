package com.argutus.core.blueprint;

import java.util.Map;

/**
 * The BlueprintHook API: how other Argutus plugins (NPC builders,
 * factions) reach the blueprint service at runtime, reflectively -
 * the house pattern. A caller resolves the live hook with
 * {@code BlueprintHook.get()} after ArgutusCore has enabled, or via
 * reflection:
 *
 *   Class<?> hookClass = Class.forName("com.argutus.core.blueprint.BlueprintHook");
 *   Object hook = hookClass.getMethod("get").invoke(null);
 *
 * All methods are null-safe: an unknown blueprint id yields null,
 * an empty bill, ineligibility, or zero royalty - never an exception.
 */
public final class BlueprintHook {

    private static volatile BlueprintHook instance;

    private final BlueprintModule module;

    BlueprintHook(BlueprintModule module) {
        this.module = module;
    }

    static void register(BlueprintHook hook) {
        instance = hook;
    }

    /** The live hook, or null when the blueprints module is not enabled. */
    public static BlueprintHook get() {
        return instance;
    }

    /** The blueprint with this id, or null. */
    public Blueprint blueprintById(String blueprintId) {
        return module.store().byId(blueprintId);
    }

    /** Bill of materials (material -> count) for a blueprint; empty when unknown. */
    public Map<String, Integer> billOf(String blueprintId) {
        Blueprint blueprint = blueprintById(blueprintId);
        return blueprint == null ? Map.of() : blueprint.billOfMaterials();
    }

    /**
     * Tyler's permission rule, evaluated at build start: may this
     * faction's NPC builders build this blueprint right now? True for
     * stock designs, checksum-matching approvals, and category-approved
     * non-private designs; a category OFF policy vetoes everything.
     * A design edited since its approval (checksum changed) is NOT
     * eligible until re-approved.
     */
    public boolean isEligibleForNpcBuild(String factionKey, String blueprintId) {
        Blueprint blueprint = blueprintById(blueprintId);
        return blueprint != null
                && module.store().approvals().isEligibleForNpcBuild(blueprint, factionKey);
    }

    /**
     * Royalty due to the blueprint's author when a build starts, at the
     * configured rate. Math only - moving the money is the builder's job.
     */
    public double royaltyDue(String blueprintId, double buildCost) {
        return BlueprintMath.royaltyDue(blueprintById(blueprintId), buildCost,
                module.royaltyRate());
    }

    /**
     * Records a faction approval of a blueprint at its CURRENT checksum
     * (scope: "once", "library" or "category"). Role gating is the
     * caller's job - see ApprovalBook.canApprove. Returns false when the
     * blueprint or scope is unknown.
     */
    public boolean recordApproval(String factionKey, String blueprintId, String scope, String by) {
        Blueprint blueprint = blueprintById(blueprintId);
        if (blueprint == null) return false;
        ApprovalBook.Scope parsed = switch (scope == null ? "" : scope.toLowerCase()) {
            case "once" -> ApprovalBook.Scope.ONE_BUILD;
            case "library" -> ApprovalBook.Scope.LIBRARY;
            case "category" -> ApprovalBook.Scope.CATEGORY;
            default -> null;
        };
        if (parsed == null) return false;
        module.store().approvals().recordApproval(new ApprovalBook.Approval(
                factionKey, blueprintId, parsed, by == null ? "" : by,
                System.currentTimeMillis(), blueprint.checksum()));
        module.store().save();
        return true;
    }
}
