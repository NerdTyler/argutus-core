package com.argutus.core.jobs;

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

/**
 * The /jobs menu GUI: the same membership rules the text commands print
 * (house GUI + text parity). During initial selection the panel is a
 * multi-pick - toggle up to the max, then Confirm locks the whole set
 * in at once, free. After that the same panel is the swap flow: edit
 * the picks and Confirm applies the difference as the day's one change
 * (an unchanged set applies for free).
 *
 * All clicks and drags in the GUI are cancelled; buttons are tagged
 * with an action id in their persistent data (house pattern).
 */
public final class JobsMenus implements Listener {

    private static final int SIZE = 54;
    private static final int SLOT_INFO = 44;
    private static final int SLOT_CONFIRM = 49;
    private static final int SLOT_CLOSE = 53;

    private final JobsModule module;
    private final NamespacedKey actionKey;

    public JobsMenus(JobsModule module) {
        this.module = module;
        this.actionKey = new NamespacedKey(module.plugin(), "jobs_action");
    }

    // ------------------------------------------------------------ opening

    public void open(Player player) {
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        JobsHolder holder = new JobsHolder();
        holder.picks.addAll(data.jobs());
        Inventory inventory = Bukkit.createInventory(holder, SIZE,
                Component.text(JobBook.inInitialSelection(data)
                        ? "Jobs - pick up to " + module.maxJobs() + ", all at once"
                        : "Jobs - your set (one swap per day)"));
        holder.setInventory(inventory);
        render(player, holder);
        player.openInventory(inventory);
    }

    private void render(Player player, JobsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        boolean initial = JobBook.inInitialSelection(data);

        int slot = 10;
        for (Job job : Job.values()) {
            boolean picked = holder.picks.contains(job);
            List<String> lore = new ArrayList<>();
            lore.add(picked ? "Picked - click to remove" : "Click to pick");
            lore.add("Pays via the " + job.skillBucket() + " work of the world.");
            inventory.setItem(slot, jobButton(job, picked, lore));
            slot++; // one row of six job buttons, slots 10-15
        }

        double multiplier = module.multiplierFor(holder.picks.size());
        inventory.setItem(SLOT_INFO, item(Material.NAME_TAG,
                holder.picks.size() + "/" + module.maxJobs() + " jobs picked"
                        + (holder.picks.isEmpty() ? "" : " - payout x" + String.format("%.2f", multiplier)),
                initial
                        ? List.of("Pick up to " + module.maxJobs() + " jobs, all at once.",
                                "Confirm locks the set in - it costs nothing.",
                                "After that: one swap per day, resetting at midnight.")
                        : List.of("Edit the picks, then Confirm to apply.",
                                JobBook.swapAvailable(data, module.today())
                                        ? "Applying a different set uses today's swap."
                                        : "Today's swap is used; a different set can apply after midnight.",
                                "An unchanged set always applies for free.")));

        boolean changed = !holder.picks.equals(data.jobs());
        inventory.setItem(SLOT_CONFIRM, button(Material.EMERALD, "confirm",
                initial ? "Confirm jobs" : (changed ? "Apply changes" : "No changes"),
                initial
                        ? List.of("Lock in this set.", "One swap per day from here.")
                        : changed
                                ? List.of("Apply this set as today's one change.")
                                : List.of("Your set already matches these picks.")));
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    // --------------------------------------------------------------- clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof JobsHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String action = clicked.getItemMeta().getPersistentDataContainer()
                .get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        if (action.equals("close")) {
            player.closeInventory();
            return;
        }
        if (action.equals("confirm")) {
            confirm(player, holder);
            return;
        }
        if (action.startsWith("job:")) {
            Job job = Job.byId(action.substring("job:".length())).orElse(null);
            if (job == null) return;
            if (holder.picks.contains(job)) {
                holder.picks.remove(job);
            } else if (holder.picks.size() >= module.maxJobs()) {
                player.sendMessage(Component.text(
                        "Only " + module.maxJobs() + " jobs per person - remove one first.",
                        NamedTextColor.RED));
                return;
            } else {
                holder.picks.add(job);
            }
            render(player, holder);
        }
    }

    private void confirm(Player player, JobsHolder holder) {
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        boolean wasInitial = JobBook.inInitialSelection(data);
        JobBook.ChangeResult result = module.book().selectJobs(
                player.getUniqueId(), holder.picks, module.today(), module.maxJobs());
        switch (result) {
            case OK -> {
                module.saveAll();
                List<String> names = new ArrayList<>();
                for (Job job : data.jobs()) names.add(job.displayName());
                player.sendMessage(Component.text("Jobs chosen: "
                        + (names.isEmpty() ? "none" : String.join(", ", names)) + ".",
                        NamedTextColor.GREEN));
                player.sendMessage(Component.text(wasInitial
                        ? "Jobs chosen - one swap per day from here. The day resets at midnight."
                        : "Set updated. One swap per day; it resets at midnight.",
                        NamedTextColor.GRAY));
                player.closeInventory();
            }
            case MAX_JOBS -> player.sendMessage(Component.text(
                    "Only " + module.maxJobs() + " jobs per person.", NamedTextColor.RED));
            case SWAP_USED -> {
                player.sendMessage(Component.text(
                        "You've used today's swap; next swap after midnight.", NamedTextColor.RED));
                render(player, holder);
            }
            default -> player.sendMessage(Component.text(
                    "That set can't be applied.", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof JobsHolder) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- items

    private ItemStack jobButton(Job job, boolean picked, List<String> lore) {
        ItemStack item = item(jobIcon(job), job.displayName(), lore);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "job:" + job.id());
        if (picked) meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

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

    private Material jobIcon(Job job) {
        return switch (job) {
            case MINER -> Material.IRON_PICKAXE;
            case WOODCUTTER -> Material.IRON_AXE;
            case DIGGER -> Material.IRON_SHOVEL;
            case FARMER -> Material.IRON_HOE;
            case FISHER -> Material.FISHING_ROD;
            case HUNTER -> Material.BOW;
        };
    }
}
