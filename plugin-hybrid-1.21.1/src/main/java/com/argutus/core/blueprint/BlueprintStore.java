package com.argutus.core.blueprint;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * The blueprint library on disk: blueprints/library.yml in the plugin
 * data folder, in the house YAML style (the same store idiom as the
 * per-player progression files). One document holds the blueprints,
 * the faction approvals + category policies + the append-only approval
 * ledger, and each player's redeemed-blueprint set.
 *
 * Layout:
 *   blueprints:      id -> {name, author, author-uuid, type, sharing,
 *                           note, blocks[], points{}, checksum}
 *   approvals:       factionId -> blueprintId -> {scope, by, when, checksum}
 *   category-policies: factionId -> TYPE -> true/false
 *   ledger:          [{faction, blueprint, scope, by, when, checksum}]
 *   redeemed:        playerUuid -> [blueprintId]
 *
 * The stored checksum is written for human inspection; the live seal
 * is always recomputed from the blueprint's fields, so a hand-edited
 * library file cannot forge authorship either.
 */
public final class BlueprintStore {

    private final File file;
    private final Logger logger;
    private final Map<String, Blueprint> blueprints = new LinkedHashMap<>();
    private final ApprovalBook approvals = new ApprovalBook();
    private final Map<UUID, Set<String>> redeemed = new LinkedHashMap<>();

    public BlueprintStore(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    // ------------------------------------------------------------ blueprints

    public Blueprint byId(String id) {
        return id == null ? null : blueprints.get(id);
    }

    /** Finds a blueprint by exact id, else by name (case-insensitive). */
    public Blueprint find(String idOrName) {
        if (idOrName == null) return null;
        Blueprint byId = blueprints.get(idOrName);
        if (byId != null) return byId;
        for (Blueprint blueprint : blueprints.values()) {
            if (blueprint.name().equalsIgnoreCase(idOrName)) return blueprint;
        }
        return null;
    }

    public List<Blueprint> all() {
        return List.copyOf(blueprints.values());
    }

    public void put(Blueprint blueprint) {
        blueprints.put(blueprint.id(), blueprint);
    }

    public int size() {
        return blueprints.size();
    }

    // ------------------------------------------------------------ approvals

    public ApprovalBook approvals() {
        return approvals;
    }

    // ------------------------------------------------------------ redeemed

    /** Blueprint ids this player has redeemed (item) into their library. */
    public Set<String> redeemedBy(UUID player) {
        return redeemed.getOrDefault(player, Set.of());
    }

    /** Redeems a blueprint for a player; false when they already had it. */
    public boolean redeem(UUID player, String blueprintId) {
        return redeemed.computeIfAbsent(player, k -> new LinkedHashSet<>()).add(blueprintId);
    }

    // ------------------------------------------------------------ persistence

    public void load() {
        blueprints.clear();
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("blueprints");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection entry = section.getConfigurationSection(id);
                if (entry == null) continue;
                Map<String, String> points = new LinkedHashMap<>();
                ConfigurationSection pointSection = entry.getConfigurationSection("points");
                if (pointSection != null) {
                    for (String name : pointSection.getKeys(false)) {
                        points.put(name, pointSection.getString(name, ""));
                    }
                }
                Sharing sharing = Sharing.parse(entry.getString("sharing", "PRIVATE"));
                blueprints.put(id, new Blueprint(
                        id,
                        entry.getString("name", id),
                        entry.getString("author", "unknown"),
                        entry.getString("author-uuid", ""),
                        entry.getString("type", "GENERIC"),
                        entry.getStringList("blocks"),
                        points,
                        sharing == null ? Sharing.PRIVATE : sharing,
                        entry.getString("note")));
            }
        }
        ConfigurationSection approvalSection = yaml.getConfigurationSection("approvals");
        if (approvalSection != null) {
            for (String factionId : approvalSection.getKeys(false)) {
                ConfigurationSection byBlueprint = approvalSection.getConfigurationSection(factionId);
                if (byBlueprint == null) continue;
                for (String blueprintId : byBlueprint.getKeys(false)) {
                    ConfigurationSection entry = byBlueprint.getConfigurationSection(blueprintId);
                    if (entry == null) continue;
                    approvals.recordApprovalSilently(new ApprovalBook.Approval(
                            factionId, blueprintId,
                            parseScope(entry.getString("scope")),
                            entry.getString("by", ""),
                            entry.getLong("when", 0L),
                            entry.getString("checksum", "")));
                }
            }
        }
        ConfigurationSection policySection = yaml.getConfigurationSection("category-policies");
        if (policySection != null) {
            for (String factionId : policySection.getKeys(false)) {
                ConfigurationSection byType = policySection.getConfigurationSection(factionId);
                if (byType == null) continue;
                for (String type : byType.getKeys(false)) {
                    approvals.setCategoryPolicy(factionId, type, byType.getBoolean(type));
                }
            }
        }
        for (Map<?, ?> entry : yaml.getMapList("ledger")) {
            approvals.restoreLedgerEntry(new ApprovalBook.Approval(
                    String.valueOf(entry.get("faction")),
                    String.valueOf(entry.get("blueprint")),
                    parseScope(entry.get("scope") == null ? null : String.valueOf(entry.get("scope"))),
                    entry.get("by") == null ? "" : String.valueOf(entry.get("by")),
                    entry.get("when") instanceof Number n ? n.longValue() : 0L,
                    entry.get("checksum") == null ? "" : String.valueOf(entry.get("checksum"))));
        }
        ConfigurationSection redeemedSection = yaml.getConfigurationSection("redeemed");
        if (redeemedSection != null) {
            for (String uuidText : redeemedSection.getKeys(false)) {
                try {
                    redeemed.put(UUID.fromString(uuidText),
                            new LinkedHashSet<>(redeemedSection.getStringList(uuidText)));
                } catch (IllegalArgumentException ignored) {
                    // A malformed UUID key is skipped, never fatal to the library.
                }
            }
        }
    }

    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Blueprint blueprint : blueprints.values()) {
            String base = "blueprints." + blueprint.id();
            yaml.set(base + ".name", blueprint.name());
            yaml.set(base + ".author", blueprint.authorName());
            yaml.set(base + ".author-uuid", blueprint.authorUuid());
            yaml.set(base + ".type", blueprint.buildingType());
            yaml.set(base + ".sharing", blueprint.sharing().name());
            if (blueprint.note() != null) yaml.set(base + ".note", blueprint.note());
            yaml.set(base + ".blocks", blueprint.blockMap());
            for (Map.Entry<String, String> point : blueprint.functionalPoints().entrySet()) {
                yaml.set(base + ".points." + point.getKey(), point.getValue());
            }
            yaml.set(base + ".checksum", blueprint.checksum());
        }
        for (Map.Entry<String, Map<String, ApprovalBook.Approval>> faction
                : approvals.approvals().entrySet()) {
            for (ApprovalBook.Approval approval : faction.getValue().values()) {
                String base = "approvals." + faction.getKey() + "." + approval.blueprintId();
                yaml.set(base + ".scope", approval.scope().name());
                yaml.set(base + ".by", approval.by());
                yaml.set(base + ".when", approval.when());
                yaml.set(base + ".checksum", approval.checksum());
            }
        }
        for (Map.Entry<String, Map<String, Boolean>> faction
                : approvals.categoryPolicies().entrySet()) {
            for (Map.Entry<String, Boolean> policy : faction.getValue().entrySet()) {
                yaml.set("category-policies." + faction.getKey() + "." + policy.getKey(),
                        policy.getValue());
            }
        }
        List<Map<String, Object>> ledger = new ArrayList<>();
        for (ApprovalBook.Approval approval : approvals.ledger()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("faction", approval.factionId());
            entry.put("blueprint", approval.blueprintId());
            entry.put("scope", approval.scope().name());
            entry.put("by", approval.by());
            entry.put("when", approval.when());
            entry.put("checksum", approval.checksum());
            ledger.add(entry);
        }
        yaml.set("ledger", ledger);
        for (Map.Entry<UUID, Set<String>> entry : redeemed.entrySet()) {
            yaml.set("redeemed." + entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                logger.warning("ArgutusCore blueprints: could not create " + parent);
                return;
            }
            yaml.save(file);
        } catch (IOException e) {
            logger.warning("ArgutusCore blueprints: could not save " + file.getName()
                    + ": " + e.getMessage());
        }
    }

    private static ApprovalBook.Scope parseScope(String text) {
        if (text != null) {
            try {
                return ApprovalBook.Scope.valueOf(text.trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {
                // fall through to the default below
            }
        }
        return ApprovalBook.Scope.LIBRARY;
    }
}
