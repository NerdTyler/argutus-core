package com.argutus.core.feller;

import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The felling trigger. Runs at HIGH with ignoreCancelled; the event itself
 * is NEVER cancelled or modified - the hand-broken log breaks exactly like
 * a vanilla chop and flows through the jobs/skills MONITOR handlers as
 * usual. When the broken log belongs to a real tree, the remaining logs
 * are handed to a FellCascade starting next tick (which first re-checks
 * that the origin block actually broke, so a protection plugin cancelling
 * the break downstream of HIGH aborts the fell cleanly).
 */
public class FellerListener implements Listener {

    private final FellerModule module;

    public FellerListener(FellerModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (!player.hasPermission("argutuscore.feller")) return;

        Block block = event.getBlock();
        if (!module.isLog(block.getType())) return;

        // Sneak rule: with sneak-disables on (default), sneaking means a
        // vanilla single-block chop; with it off, the rule inverts and
        // sneaking is how you fell. Fell exactly when the two disagree.
        if (player.isSneaking() == module.sneakDisables()) return;

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (module.requireAxe() && !module.isAxe(hand.getType())) return;

        // Player-placed logs never start a fell (anti-farm guard; they pay
        // nothing and grant nothing either, per the jobs/skills listeners).
        if (module.isPlayerPlaced(block)) return;

        World world = block.getWorld();
        TreeScan.BlockView view = new TreeScan.BlockView() {
            @Override
            public String typeAt(int x, int y, int z) {
                return world.getBlockAt(x, y, z).getType().name();
            }

            @Override
            public boolean isPlaced(int x, int y, int z) {
                return module.isPlayerPlaced(world.getBlockAt(x, y, z));
            }
        };

        TreeScan.Result result = TreeScan.scan(view, block.getX(), block.getY(), block.getZ(),
                module.logTypes(), module.leafTypes(), module.maxBlocks(), module.leafRadius());
        if (!result.fellable()) return;

        TreeScan.Pos origin = new TreeScan.Pos(block.getX(), block.getY(), block.getZ());
        List<TreeScan.Pos> cascadeLogs = new ArrayList<>(result.logs());
        cascadeLogs.remove(origin);
        if (cascadeLogs.isEmpty()) return;

        // Start next tick, once the origin's break is final: if the origin
        // is still standing then, something cancelled the break after HIGH
        // and there is nothing to fell.
        module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> {
            if (module.isLog(block.getType())) return;
            if (!player.isOnline()) return;
            new FellCascade(module, player, world,
                    block.getLocation().add(0.5, 0.5, 0.5), cascadeLogs)
                    .runTaskTimer(module.plugin(), 1L, module.fellDelayTicks());
        });
    }
}
