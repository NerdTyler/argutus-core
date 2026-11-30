package com.argutus.core.skills;
import com.argutus.core.module.Format;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The skills menu GUI: the GUI leg of /skills and /skill (house GUI +
 * text parity, since 1.7.5). The overview carries the same figures
 * bare /skills prints; clicking a skill opens its detail view with
 * the same lines /skill &lt;name&gt; prints - both read through the
 * module's own accessors (progressOf, perkChance, combat bonuses), so
 * the two legs cannot drift. Read-only: no click changes any state.
 *
 * All clicks and drags are cancelled; buttons carry an action id in
 * their persistent data (house pattern).
 */
public final class SkillsMenus implements Listener {

    private static final int SIZE = 54;
    private static final int SLOT_INFO = 44;
    private static final int SLOT_BACK = 49;
    private static final int SLOT_COREHUB = 52;
    private static final int SLOT_CLOSE = 53;

    private final SkillsModule module;
    private final NamespacedKey actionKey;

    public SkillsMenus(SkillsModule module) {
        this.module = module;
        this.actionKey = new NamespacedKey(module.plugin(), "skills_action");
    }

    // ------------------------------------------------------------ opening

    public void open(Player player) {
        SkillsHolder holder = new SkillsHolder();
        Inventory inventory = Bukkit.createInventory(holder, SIZE, Component.text("Skills"));
        holder.setInventory(inventory);
        render(player, holder);
        player.openInventory(inventory);
    }

    private void render(Player player, SkillsHolder holder) {
        if (holder.selected == null) {
            renderOverview(player, holder);
        } else {
            renderDetail(player, holder);
        }
        // The route back to the /core hub (GUI-flow S9).
        holder.getInventory().setItem(SLOT_COREHUB, button(Material.COMPASS, "corehub",
                "ArgutusCore hub", List.of("Back to the /core menu hub.")));
    }

    private void renderOverview(Player player, SkillsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        UUID id = player.getUniqueId();
        int slot = 10;
        for (Skill skill : Skill.values()) {
            SkillMath.Progress progress = module.progressOf(id, skill);
            inventory.setItem(slot++, button(skillIcon(skill), "skill:" + skill.id(),
                    skill.displayName() + " - level " + progress.level(),
                    List.of(Format.trimNumber(progress.xpIntoLevel()) + "/"
                                    + Format.trimNumber(progress.xpToNext()) + " XP",
                            "Click for detail.")));
        }
        inventory.setItem(SLOT_INFO, item(Material.NAME_TAG, "Perk power cap",
                List.of("Perk power stops growing at level " + module.perkCapLevel() + ".",
                        "Levels past that are standing.")));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    private void renderDetail(Player player, SkillsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        Skill skill = holder.selected;
        UUID id = player.getUniqueId();
        SkillMath.Progress progress = module.progressOf(id, skill);
        double totalXp = module.book().xp(id, skill);

        List<String> lines = new ArrayList<>();
        lines.add("XP: " + Format.trimNumber(totalXp) + " total - "
                + Format.trimNumber(progress.xpIntoLevel()) + "/"
                + Format.trimNumber(progress.xpToNext()) + " to level " + (progress.level() + 1));
        switch (skill) {
            case MINING -> lines.add(perkLine("Double-drop chance on ores", module.perkChance(id, skill)));
            case WOODCUTTING -> lines.add(perkLine("Double-log chance", module.perkChance(id, skill)));
            case EXCAVATION -> lines.add(perkLine("Bonus treasure chance", module.perkChance(id, skill)));
            case FARMING -> lines.add(perkLine("Double-yield chance on mature crops", module.perkChance(id, skill)));
            case FISHING -> lines.add(perkLine("Double-catch chance", module.perkChance(id, skill)));
            case COMBAT -> {
                lines.add(perkLine("Damage bonus vs mobs", module.combatDamageBonus(id)));
                lines.add(perkLine("Knockback resistance when hit by a player",
                        module.combatKnockbackBonus(id)));
            }
        }
        if (progress.level() > module.perkCapLevel()) {
            lines.add("Past the level " + module.perkCapLevel()
                    + " power cap - this level is standing only.");
        }
        inventory.setItem(4, item(skillIcon(skill),
                skill.displayName() + ": level " + progress.level(), lines));
        inventory.setItem(SLOT_BACK, button(Material.ARROW, "overview",
                "Back to all skills", List.of()));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    private String perkLine(String label, double fraction) {
        return label + ": " + String.format("%.1f%%", fraction * 100);
    }

    // --------------------------------------------------------------- clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SkillsHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String action = clicked.getItemMeta().getPersistentDataContainer()
                .get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        if (action.equals("close")) {
            player.closeInventory();
        } else if (action.equals("corehub")) {
            player.closeInventory();
            if (!player.performCommand("core menu")) {
                player.sendMessage(Component.text(
                        "That action is unavailable right now.", NamedTextColor.RED));
            }
        } else if (action.equals("overview")) {
            holder.selected = null;
            render(player, holder);
        } else if (action.startsWith("skill:")) {
            Skill skill = Skill.byId(action.substring("skill:".length())).orElse(null);
            if (skill == null) return;
            holder.selected = skill;
            render(player, holder);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof SkillsHolder) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- items

    private ItemStack button(Material material, String action, String name, List<String> lore) {
        ItemStack item = item(material, name, lore);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.GOLD));
        List<Component> loreComponents = new ArrayList<>();
        for (String line : lore) {
            loreComponents.add(Component.text(line, NamedTextColor.GRAY));
        }
        meta.lore(loreComponents);
        item.setItemMeta(meta);
        return item;
    }

    private Material skillIcon(Skill skill) {
        return switch (skill) {
            case MINING -> Material.IRON_PICKAXE;
            case WOODCUTTING -> Material.IRON_AXE;
            case EXCAVATION -> Material.IRON_SHOVEL;
            case FARMING -> Material.IRON_HOE;
            case FISHING -> Material.FISHING_ROD;
            case COMBAT -> Material.IRON_SWORD;
        };
    }
}
