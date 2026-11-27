package com.argutus.core.feller;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * One tree coming down (Tyler's amendment, 2026-11-25 21:05): a deliberate
 * cascade, one log per fell-delay-ticks - never an instant pop. A 30-log
 * tree at the default 2 ticks/log visibly falls over ~3 seconds, and the
 * max-blocks cap bounds the longest possible cascade.
 *
 * Once started, the cascade is a world process: it keeps going when the
 * player walks away. It stops only when the tree is done, the tool is
 * gone/swapped/about to break, or the player logs off (an offline player
 * cannot be credited, and no log is ever felled without its credit).
 *
 * Every log felled here is credited individually through
 * FellerModule.creditLog - the same earn/award services a manual chop
 * uses - so the whole tree counts in jobs and skills, log by log.
 */
public class FellCascade extends BukkitRunnable {

    private final FellerModule module;
    private final Player player;
    private final World world;
    private final Location base;
    private final Deque<TreeScan.Pos> remaining;

    public FellCascade(FellerModule module, Player player, World world, Location base,
                       List<TreeScan.Pos> logs) {
        this.module = module;
        this.player = player;
        this.world = world;
        this.base = base;
        this.remaining = new ArrayDeque<>(logs);
    }

    @Override
    public void run() {
        if (!player.isOnline()) {
            cancel();
            return;
        }
        TreeScan.Pos pos = remaining.poll();
        if (pos == null) {
            cancel();
            return;
        }

        Block block = world.getBlockAt(pos.x(), pos.y(), pos.z());
        Material type = block.getType();
        // The world moved on (another player, physics, a second cascade):
        // a log that is no longer there earns nothing and costs nothing.
        if (!module.isLog(type)) return;
        // Placed after the scan (or missed by it): placed logs never fell.
        if (module.isPlayerPlaced(block)) return;

        ItemStack tool = player.getInventory().getItemInMainHand();
        if (module.requireAxe() && !module.isAxe(tool.getType())) {
            cancel(); // tool swapped away or gone: the fell ends, the rest stands
            return;
        }

        boolean survivalLike = player.getGameMode() == GameMode.SURVIVAL
                || player.getGameMode() == GameMode.ADVENTURE;
        // Never spend the axe's last durability point on a felled log: if
        // one more point of damage would break it, the fell stops here and
        // the rest of the tree stays standing (TreeFeller common sense).
        if (survivalLike && axeWouldBreak(tool)) {
            cancel();
            return;
        }

        // Collect drops BEFORE breaking, then fell the log and pile its
        // drops at the base of the tree.
        List<ItemStack> drops = List.copyOf(block.getDrops(tool, player));
        block.setType(Material.AIR);
        for (ItemStack drop : drops) {
            if (drop != null && drop.getType() != Material.AIR) {
                world.dropItemNaturally(base, drop);
            }
        }

        // Per-log credit through the shared jobs/skills services. The
        // natural drops were computed above, while the block still stood,
        // so the double-log perk roll clones from the same list.
        module.creditLog(player, type, drops, base.clone().add(0, 0.5, 0));

        if (survivalLike) {
            damageAxe(tool);
            if (module.exhaustionPerLog() > 0) {
                player.setExhaustion(player.getExhaustion()
                        + (float) module.exhaustionPerLog());
            }
        }
    }

    /** True when the item is damageable and one more point of damage breaks it. */
    private boolean axeWouldBreak(ItemStack item) {
        if (item == null || item.getType().getMaxDurability() <= 0) return false;
        if (!(item.getItemMeta() instanceof Damageable damageable)) return false;
        return item.getType().getMaxDurability() - damageable.getDamage() <= 1;
    }

    /**
     * Applies one point of tool damage through Paper's standard item-damage
     * path (fires PlayerItemDamageEvent, Unbreaking applies naturally).
     * axeWouldBreak has already guaranteed this point cannot break the tool,
     * so the returned stack is the same axe, one point poorer.
     */
    private void damageAxe(ItemStack item) {
        ItemStack damaged = item.damage(1, player);
        player.getInventory().setItemInMainHand(damaged);
    }
}
