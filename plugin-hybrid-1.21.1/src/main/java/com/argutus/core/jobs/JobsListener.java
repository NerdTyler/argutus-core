package com.argutus.core.jobs;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;

/**
 * Feeds job actions into the JobBook. Paying handlers run at MONITOR with
 * ignoreCancelled so players are only paid for actions that actually
 * happened. The placed-block tracker records materials that pay under
 * Miner/Digger/Woodcutter, plus the placeable-produce set (melon, pumpkin,
 * sugar cane, bamboo, cactus, kelp - Tyler's 2026-11-25 20:18 ruling).
 * Seed-planted crops are NOT tracked: they cannot be placed in mature
 * form, and the maturity check is their anti-farm guard.
 */
public class JobsListener implements Listener {

    private final JobsModule module;

    public JobsListener(JobsModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        Material material = block.getType();
        String key = PlacedTracker.key(block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ());

        // Spawner destruction bounty (Hunter). Checked before the tracker:
        // vanilla survival cannot place spawners, so there is no
        // place-break loop to guard (Phase 2 spec, Decision 4).
        if (material == Material.SPAWNER) {
            module.tracker().remove(key);
            module.earn(player, Job.HUNTER, module.spawnerBounty(), material.name());
            return;
        }

        // Player-placed blocks pay nothing (anti-farm, Decision 3 - the
        // tracked set includes placeable produce per Tyler's 20:18 ruling).
        boolean tracked = module.rates().paysAnyOf(material.name(), Job.MINER, Job.DIGGER, Job.WOODCUTTER)
                || PlacedTracker.isPlaceableProduce(material.name());
        if (tracked && module.tracker().remove(key)) {
            return;
        }

        // Farmer: only mature crops pay.
        if (module.rates().pays(Job.FARMER, material.name())) {
            if (block.getBlockData() instanceof Ageable ageable) {
                if (ageable.getAge() >= ageable.getMaximumAge()) {
                    module.earn(player, Job.FARMER, module.rates().rate(Job.FARMER, material.name()),
                            material.name());
                }
            } else if (module.isModdedCrop(material.name())
                    && ModdedCrops.isMature(block.getBlockData().getAsString(),
                            module.moddedCropMaxAge())) {
                // Hybrid modpack path: Youer's BlockData for modded
                // blocks is not Ageable (probe-verified), so maturity is
                // read from the block state string. Same anti-farm rule:
                // immature crops pay nothing, and a crop block can never
                // be placed in mature form.
                module.earn(player, Job.FARMER, module.rates().rate(Job.FARMER, material.name()),
                        material.name());
            }
            return;
        }

        module.rates().jobFor(material.name()).ifPresent(job -> {
            if (job != Job.FARMER && job != Job.FISHER && job != Job.HUNTER) {
                module.earn(player, job, module.rates().rate(job, material.name()), material.name());
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        String materialName = block.getType().name();
        if (module.rates().paysAnyOf(materialName, Job.MINER, Job.DIGGER, Job.WOODCUTTER)
                || PlacedTracker.isPlaceableProduce(materialName)) {
            module.tracker().add(PlacedTracker.key(block.getWorld().getName(),
                    block.getX(), block.getY(), block.getZ()));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER) {
            event.getEntity().getPersistentDataContainer()
                    .set(module.spawnerKey(), PersistentDataType.BYTE, (byte) 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        String type = event.getEntityType().name();
        double rate = module.rates().rate(Job.HUNTER, type);
        if (rate <= 0) return;
        Entity entity = event.getEntity();
        boolean spawnerBorn = entity.getPersistentDataContainer()
                .has(module.spawnerKey(), PersistentDataType.BYTE);
        module.earn(killer, Job.HUNTER, spawnerBorn ? rate * module.spawnerFraction() : rate, type);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(event.getCaught() instanceof Item item)) return;
        double rate = module.rates().rate(Job.FISHER, item.getItemStack().getType().name());
        if (rate > 0) {
            module.earn(event.getPlayer(), Job.FISHER, rate * item.getItemStack().getAmount(),
                    item.getItemStack().getType().name());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        module.loadPlayer(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        module.onPlayerQuit(event.getPlayer().getUniqueId());
    }
}
