package com.argutus.core.livestock;

import org.bukkit.Material;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

import java.util.Set;

/**
 * Feeds husbandry actions into the livestock module's credit path.
 * Paying handlers run at MONITOR with ignoreCancelled, so players are
 * only paid for actions that actually happened - the jobs/skills
 * listener discipline, unchanged.
 *
 * The provenance law is enforced here, at the event edge: nothing
 * without the tag is ever credited (see Provenance), and the tag is
 * written in exactly one place - the breed handler, when a player
 * breeds. Vanilla consumed the feed before the breed event can fire,
 * so the event itself is the feed receipt.
 */
public class LivestockListener implements Listener {

    /** Species a bucket can milk (vanilla behaviour). */
    private static final Set<String> MILKABLE = Set.of("COW", "MOOSHROOM", "GOAT");

    private final LivestockModule module;

    public LivestockListener(LivestockModule module) {
        this.module = module;
    }

    // ------------------------------------------------------------- breeding

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent event) {
        // Parents first: a provenance parent that matured unobserved
        // settles its own raising credit before the new calf is tagged.
        module.settleRaising(event.getMother());
        module.settleRaising(event.getFather());

        LivingEntity baby = event.getEntity();
        if (!(event.getBreeder() instanceof Player player)) {
            return; // no player breeder: no provenance is created, no pay
        }
        if (!Provenance.breedCreatesProvenance(true)) return;
        module.tagNewborn(baby, player.getUniqueId());
        module.credit(player, LivestockRates.Activity.BREED, baby.getType().name());
    }

    // -------------------------------------------------------------- shearing

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent event) {
        if (!(event.getEntity() instanceof Sheep sheep)) return;
        if (!Provenance.harvestPays(module.isProvenance(sheep))) return;
        module.settleRaising(sheep);
        if (!module.tryShearCooldown(sheep.getUniqueId())) return;
        module.credit(event.getPlayer(), LivestockRates.Activity.SHEAR, sheep.getType().name());
    }

    // --------------------------------------------------------------- milking

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMilk(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (player.getInventory().getItemInMainHand().getType() != Material.BUCKET) return;
        Entity target = event.getRightClicked();
        if (!(target instanceof Ageable ageable) || !ageable.isAdult()) return;
        if (!MILKABLE.contains(target.getType().name())) return;
        if (!Provenance.harvestPays(module.isProvenance(target))) return;
        module.settleRaising((LivingEntity) target);
        if (!module.tryMilkCooldown(target.getUniqueId())) return;
        module.credit(player, LivestockRates.Activity.MILK, target.getType().name());
    }

    // ------------------------------------------------------------------ eggs

    /**
     * A provenance chicken's egg is tagged on the item entity as it
     * drops; the collection is paid at pickup. If a platform build
     * ever stops firing this event for egg-laying, eggs simply never
     * pay - fail-closed, never fail-open (Phase 5 spec).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEggDrop(EntityDropItemEvent event) {
        if (!(event.getEntity() instanceof Chicken chicken)) return;
        Item item = event.getItemDrop();
        if (item.getItemStack().getType() != Material.EGG) return;
        if (!module.isProvenance(chicken)) return;
        item.getPersistentDataContainer().set(module.eggKey(), PersistentDataType.BYTE, (byte) 1);
    }

    /**
     * Eggs actually taken in one pickup: the item stack's size minus
     * what the event leaves behind, floored at 0 (audit B-2.1). Laid
     * eggs merge into stacks on the ground, so a pickup event can move
     * anywhere from 0 to a full stack of eggs - the payout prices the
     * eggs taken, never the event itself.
     */
    static int eggsTaken(int stackAmount, int remaining) {
        return Math.max(0, stackAmount - remaining);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEggPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Item item = event.getItem();
        if (item.getItemStack().getType() != Material.EGG) return;
        if (!item.getPersistentDataContainer().has(module.eggKey(), PersistentDataType.BYTE)) return;
        int taken = eggsTaken(item.getItemStack().getAmount(), event.getRemaining());
        if (taken <= 0) return;
        module.credit(player, LivestockRates.Activity.EGGS, "CHICKEN", taken);
    }

    // ------------------------------------------------------------- slaughter

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSlaughter(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!module.isProvenance(entity)) return;
        // The breeder's raising credit settles at death if it matured
        // unobserved - whether or not a player lands the kill.
        module.settleRaising(entity);
        Player killer = entity.getKiller();
        if (killer == null) return;
        boolean adult = entity instanceof Ageable ageable && ageable.isAdult();
        if (!Provenance.slaughterPays(true, adult)) return;
        module.credit(killer, LivestockRates.Activity.SLAUGHTER, entity.getType().name());
    }
}
