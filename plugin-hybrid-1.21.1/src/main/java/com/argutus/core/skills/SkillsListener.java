package com.argutus.core.skills;

import com.argutus.core.jobs.ModdedCrops;
import com.argutus.core.jobs.PlacedTracker;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Feeds skill XP and applies the passive perks. Paying/XP handlers run at
 * MONITOR with ignoreCancelled so XP is only granted for actions that
 * actually happened.
 *
 * The placed-block guard needs one trick: the jobs listener REMOVES a
 * block from its tracker when it breaks (also at MONITOR, and it runs
 * first), so by MONITOR time "was this placed?" is unanswerable. A HIGH
 * handler therefore snapshots the answer into a short-lived set, and the
 * MONITOR handler consumes it. Entries expire in seconds and are keyed by
 * player + position, so a stale entry can at worst suppress one award.
 */
public class SkillsListener implements Listener {

    private static final long PLACED_RECORD_TTL_MILLIS = 10_000;

    /** Seed-planted crops: cannot be placed in mature form, so the Ageable
     *  maturity check is their anti-farm guard (mirrors the jobs farmer set). */
    private static final java.util.Set<String> MATURITY_GATED_CROPS = java.util.Set.of(
            "WHEAT", "CARROTS", "POTATOES", "BEETROOTS", "NETHER_WART", "COCOA", "SWEET_BERRY_BUSH");

    private final SkillsModule module;
    private final Random random = new Random();
    private final Map<String, Long> placedBreaks = new ConcurrentHashMap<>();
    private final Map<UUID, Double> knockbackRestore = new HashMap<>();

    public SkillsListener(SkillsModule module) {
        this.module = module;
    }

    // ------------------------------------------------------------ block XP

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreakEarly(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (module.isPlayerPlaced(block)) {
            placedBreaks.put(recordKey(event.getPlayer(), block), System.currentTimeMillis());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        Material material = block.getType();
        if (material == Material.SPAWNER) return; // spawner bounty is a jobs payout, not skill XP

        Long recorded = placedBreaks.remove(recordKey(player, block));
        if (recorded != null && System.currentTimeMillis() - recorded < PLACED_RECORD_TTL_MILLIS) {
            return; // player-placed block: no XP, no perks (anti-farm guard)
        }

        Skill skill = module.rates().skillFor(material.name()).orElse(null);
        if (skill == null) return;

        // Farming: immature seed-planted crops grant nothing (the maturity
        // check is their guard). Placeable produce (melon, pumpkin, cane,
        // bamboo, cactus, kelp) has no maturity gate - its guard is the
        // placed-block check above, and grown segments pay normally.
        if (skill == Skill.FARMING
                && MATURITY_GATED_CROPS.contains(material.name())
                && block.getBlockData() instanceof Ageable ageable
                && ageable.getAge() < ageable.getMaximumAge()) {
            return;
        }

        // Hybrid modpack path: modded crops (Pam's HarvestCraft) are not
        // Ageable on Youer, so their maturity gate reads the age from the
        // block state string - immature modded crops grant no Farming XP,
        // mirroring the Farmer pay gate in the jobs module.
        if (skill == Skill.FARMING
                && module.isModdedCrop(material.name())
                && !ModdedCrops.isMature(block.getBlockData().getAsString(),
                        module.moddedCropMaxAge())) {
            return;
        }

        double xp = module.rates().rate(skill, material.name());
        if (xp > 0) {
            module.awardXp(player, skill, xp);
        }
        applyBlockPerk(player, block, skill);
    }

    private void applyBlockPerk(Player player, Block block, Skill skill) {
        double chance = module.perkChance(player.getUniqueId(), skill);
        if (chance <= 0 || random.nextDouble() >= chance) return;
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        switch (skill) {
            case MINING, WOODCUTTING, FARMING -> {
                ItemStack tool = player.getInventory().getItemInMainHand();
                for (ItemStack drop : block.getDrops(tool, player)) {
                    if (drop != null && drop.getType() != Material.AIR) {
                        block.getWorld().dropItemNaturally(center, drop.clone());
                    }
                }
            }
            case EXCAVATION -> module.rates().pickTreasure(random).ifPresent(name -> {
                Material treasure = Material.matchMaterial(name);
                if (treasure != null) {
                    block.getWorld().dropItemNaturally(center, new ItemStack(treasure));
                }
            });
            default -> {
            }
        }
    }

    // --------------------------------------------------------------- combat

    /**
     * Combat perk: damage bonus vs mobs only (Decision 3). Against players
     * the skill grants NO damage - instead the DEFENDING player's knockback
     * resistance gets a tiny, temporary smoothing bump for this one hit.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player attacker = attackerOf(event);
        Entity victim = event.getEntity();

        if (victim instanceof Player victimPlayer) {
            if (attacker != null && !attacker.getUniqueId().equals(victimPlayer.getUniqueId())) {
                double bonus = module.combatKnockbackBonus(victimPlayer.getUniqueId());
                if (bonus > 0) applyKnockbackSmoothing(victimPlayer, bonus);
            }
            return;
        }
        if (attacker != null && victim instanceof LivingEntity) {
            double bonus = module.combatDamageBonus(attacker.getUniqueId());
            if (bonus > 0) {
                event.setDamage(event.getDamage() * (1.0 + bonus));
            }
        }
    }

    private void applyKnockbackSmoothing(Player victim, double bonus) {
        AttributeInstance attribute = victim.getAttribute(Attribute.GENERIC_KNOCKBACK_RESISTANCE);
        if (attribute == null) return;
        UUID id = victim.getUniqueId();
        if (knockbackRestore.containsKey(id)) return; // already boosted for this tick's hits
        double original = attribute.getBaseValue();
        if (original >= 1.0) return;
        knockbackRestore.put(id, original);
        attribute.setBaseValue(Math.min(1.0, original + bonus));
        module.runNextTick(() -> {
            Double restore = knockbackRestore.remove(id);
            if (restore != null) {
                attribute.setBaseValue(restore);
            }
        });
    }

    private Player attackerOf(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player) return player;
        if (event.getDamager() instanceof Projectile projectile
                && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        double xp = module.rates().rate(Skill.COMBAT, event.getEntityType().name());
        if (xp <= 0) return;
        if (module.isSpawnerBorn(event.getEntity())) {
            xp = SkillMath.applyFraction(xp, module.spawnerXpFraction());
        }
        module.awardXp(killer, Skill.COMBAT, xp);
    }

    // --------------------------------------------------------------- fishing

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(event.getCaught() instanceof Item item)) return;
        Player player = event.getPlayer();
        ItemStack caught = item.getItemStack();
        double xp = module.rates().rate(Skill.FISHING, caught.getType().name()) * caught.getAmount();
        if (xp > 0) {
            module.awardXp(player, Skill.FISHING, xp);
        }
        double chance = module.perkChance(player.getUniqueId(), Skill.FISHING);
        if (chance > 0 && random.nextDouble() < chance) {
            player.getWorld().dropItemNaturally(player.getLocation(), caught.clone());
        }
    }

    // ----------------------------------------------------------------- misc

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        module.loadPlayer(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        module.onPlayerQuit(event.getPlayer().getUniqueId());
    }

    private String recordKey(Player player, Block block) {
        return player.getUniqueId() + ";" + PlacedTracker.key(block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ());
    }
}
