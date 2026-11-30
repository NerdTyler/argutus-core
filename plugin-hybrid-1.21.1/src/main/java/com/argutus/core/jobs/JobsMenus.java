package com.argutus.core.jobs;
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
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The /jobs menu GUI: the same membership rules the text commands
 * print (house GUI + text parity). The panel has two views: the picks
 * panel and a read-only status & stats view carrying everything bare
 * /jobs and /jobs stats print.
 *
 * Membership edits follow the ONE rule both surfaces share since
 * 1.7.5 - the per-change rule of the text commands. During initial
 * selection, toggles + Confirm apply each difference through
 * JobBook.join/leave: free, and NOT a commit (locking in is its own
 * button, exactly as /jobs confirm is its own command). After the
 * selection is committed, Confirm classifies the edit
 * (JobBook.classifyChange) and applies it as the single join, leave
 * or swap it is; an edit spanning more than one change is refused,
 * never applied as a whole-set replacement for one daily swap.
 *
 * All clicks and drags in the GUI are cancelled; buttons are tagged
 * with an action id in their persistent data (house pattern).
 *
 * GUI-flow fix pass (1.7.9): lock-in - the plugin's one irreversible
 * player action - is a two-click arm, not a single click (S1);
 * closing the panel with un-applied picks warns in chat that the
 * edits were NOT applied and are discarded (S2, named choice:
 * warn-and-discard - a preserved draft could resurrect a stale edit
 * against a since-changed set, while the warning kills the actual
 * harm, the false belief that the edit applied); Confirm never
 * closes the panel, in either phase - it applies and re-renders, so
 * the button's exit behaviour no longer flips with invisible state
 * (S3); and the panel carries a route back to the /core hub (S9).
 *
 * Tail fix (1.7.10, GUI-flow re-audit NEW-1): the armed lock-in
 * button promised "do anything else to back out", but only a pick
 * toggle actually disarmed - a detour through the status view and
 * back left the arm live. The click handler now disarms on every
 * action except the lock-in button itself (the Essentials delete
 * arm's preamble, and the contract ConfirmArm's javadoc already
 * stated), so the words and the mechanism agree.
 */
public final class JobsMenus implements Listener {

    private static final int SIZE = 54;
    private static final int SLOT_STATUS = 45;
    private static final int SLOT_LOCKIN = 46;
    private static final int SLOT_INFO = 44;
    private static final int SLOT_CONFIRM = 49;
    private static final int SLOT_BACK = 49;
    private static final int SLOT_COREHUB = 52;
    private static final int SLOT_CLOSE = 53;

    /**
     * Whether the panel's draft picks differ from the live set - the
     * close-warning test (S2): a close only warns when there is an
     * un-applied edit to lose. Pure - pinnable without a server.
     */
    static boolean picksDiffer(Set<Job> picks, Set<Job> live) {
        return !picks.equals(live);
    }

    /**
     * Whether a click on the named panel action drops the lock-in
     * arm - every action except the lock-in button itself (1.7.10,
     * GUI-flow re-audit NEW-1). The armed lore and the arming
     * message promise "do anything else to back out"; the click
     * handler disarms on exactly this test, so the promise and the
     * mechanism cannot drift apart again. Pure - pinnable without
     * a server.
     */
    static boolean disarmsLockIn(String action) {
        return !"lockin".equals(action);
    }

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
        if (holder.showStatus) {
            renderStatus(player, holder);
        } else {
            renderPicks(player, holder);
        }
        // The route back to the /core hub (S9): the hub is a home
        // base, not just a launcher.
        holder.getInventory().setItem(SLOT_COREHUB, button(Material.COMPASS, "corehub",
                "ArgutusCore hub", List.of("Back to the /core menu hub.")));
    }

    private void renderPicks(Player player, JobsHolder holder) {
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
                                "Confirm applies the picks - it costs nothing and does not lock in.",
                                "Lock in (or /jobs confirm, or your first earnings) ends the free editing.")
                        : List.of("Edit the picks by ONE change - a join, a leave or a swap -",
                                "then Confirm to apply it, exactly like the /jobs commands.",
                                JobBook.swapAvailable(data, module.today())
                                        ? "Today's change is still available."
                                        : "Today's change is used; the next opens after midnight.",
                                "An unchanged set always applies for free.")));

        boolean changed = !holder.picks.equals(data.jobs());
        inventory.setItem(SLOT_CONFIRM, button(Material.EMERALD, "confirm",
                initial ? "Apply picks" : (changed ? "Apply the change" : "No changes"),
                initial
                        ? List.of("Apply these picks - free, and not a lock-in.")
                        : changed
                                ? List.of("Apply this one change as today's change.")
                                : List.of("Your set already matches these picks.")));
        inventory.setItem(SLOT_STATUS, button(Material.BOOK, "status",
                "Your status & stats",
                List.of("Your jobs, today's earnings vs the cap,",
                        "banked XP and lifetime stats - the /jobs readout.")));
        if (initial) {
            // Two-click arm (S1): the first click arms and re-renders
            // in the armed state; only the second click locks in.
            inventory.setItem(SLOT_LOCKIN, holder.lockInArm.armed()
                    ? button(Material.GOLD_INGOT, "lockin",
                            "Click again to LOCK IN",
                            List.of("Locking in ends the free initial selection for good.",
                                    "From here: one change per day, every day.",
                                    "Click again to lock in, or do anything else to back out."))
                    : button(Material.GOLD_INGOT, "lockin",
                            "Lock in this set",
                            List.of("End the free initial selection (same as /jobs confirm).",
                                    "From here: one change per day.",
                                    "This cannot be undone - the button asks twice.")));
        }
        inventory.setItem(SLOT_CLOSE, button(Material.BARRIER, "close", "Close", List.of()));
    }

    // --------------------------------------------------------- status view

    /** The GUI leg of bare /jobs + /jobs stats: same accessors, same figures. */
    private void renderStatus(Player player, JobsHolder holder) {
        Inventory inventory = holder.getInventory();
        inventory.clear();
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        JobBook.rollover(data, module.today());

        List<String> status = new ArrayList<>();
        if (data.jobs().isEmpty()) {
            status.add(JobBook.inInitialSelection(data)
                    ? "You have no jobs yet - pick up to " + module.maxJobs() + " in the picks panel."
                    : "You have no jobs. Join one in the picks panel.");
        } else {
            List<String> names = new ArrayList<>();
            for (Job job : data.jobs()) names.add(job.displayName());
            status.add("Your jobs (" + data.jobs().size() + "/" + module.maxJobs() + "): "
                    + String.join(", ", names)
                    + " - payout x" + String.format("%.2f", module.multiplierFor(data.jobs().size())));
        }
        status.add("Today: " + module.formatMoney(data.earnedToday())
                + " of " + module.formatMoney(module.dailyCap()) + " cap"
                + (data.pending() > 0 ? " (" + module.formatMoney(data.pending()) + " settling)" : ""));
        List<String> banked = new ArrayList<>();
        for (Map.Entry<String, Double> entry : data.bankedXp().entrySet()) {
            if (entry.getValue() > 0) {
                banked.add(Format.capitalize(entry.getKey()) + " " + Format.trimNumber(entry.getValue()));
            }
        }
        if (!banked.isEmpty()) {
            status.add("Banked XP (past the cap): " + String.join(", ", banked));
        }
        if (JobBook.inInitialSelection(data)) {
            status.add("Initial selection: changes are free until you lock in or start earning.");
        } else if (JobBook.swapAvailable(data, module.today())) {
            status.add("Today's swap is still available (one job change per day).");
        } else {
            status.add("You've used today's swap; next swap after midnight.");
        }
        inventory.setItem(4, item(Material.PAPER, "Your status", status));

        boolean anyStats = false;
        int slot = 19;
        for (Job job : Job.values()) {
            long actions = data.lifetimeActions().getOrDefault(job, 0L);
            double earnings = data.lifetimeEarnings().getOrDefault(job, 0.0);
            if (actions == 0 && earnings == 0) continue;
            anyStats = true;
            inventory.setItem(slot++, item(jobIcon(job), job.displayName(),
                    List.of(actions + " actions, " + module.formatMoney(earnings) + " earned",
                            "Lifetime, as /jobs stats prints.")));
        }
        if (!anyStats) {
            inventory.setItem(19, item(Material.GRAY_DYE, "Job stats (lifetime)",
                    List.of("Nothing yet - join a job and get to work.")));
        } else {
            inventory.setItem(13, item(Material.NAME_TAG, "Job stats (lifetime)",
                    List.of("Per-job actions and earnings, all time.")));
        }

        inventory.setItem(SLOT_BACK, button(Material.ARROW, "picks",
                "Back to job picks", List.of()));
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
        // Any action other than clicking the lock-in button itself
        // drops the arm (1.7.10, re-audit NEW-1) - the same preamble
        // the Essentials delete arm runs. Arming, detouring to the
        // status view and coming back no longer leaves a live arm
        // waiting for a click the player thinks only re-arms.
        if (disarmsLockIn(action)) {
            holder.lockInArm.disarm();
        }
        switch (action) {
            case "close" -> player.closeInventory();
            case "corehub" -> {
                player.closeInventory();
                if (!player.performCommand("core menu")) {
                    player.sendMessage(Component.text(
                            "That action is unavailable right now.", NamedTextColor.RED));
                }
            }
            case "confirm" -> confirm(player, holder);
            case "lockin" -> lockIn(player, holder);
            case "status" -> {
                holder.showStatus = true;
                render(player, holder);
            }
            case "picks" -> {
                holder.showStatus = false;
                render(player, holder);
            }
            default -> {
                if (action.startsWith("job:") && !holder.showStatus) {
                    togglePick(player, holder, action.substring("job:".length()));
                }
            }
        }
    }

    private void togglePick(Player player, JobsHolder holder, String jobId) {
        Job job = Job.byId(jobId).orElse(null);
        if (job == null) return;
        // Any edit disarms lock-in: the armed set is no longer the
        // set on screen (S1).
        holder.lockInArm.disarm();
        if (holder.picks.contains(job)) {
            holder.picks.remove(job);
        } else if (holder.picks.size() >= module.maxJobs()) {
            player.sendMessage(Component.text(
                    "Only " + module.maxJobs() + " jobs per person - remove one first.",
                    NamedTextColor.RED));
            // Re-render before returning: the disarm above must
            // show on the lock-in button at once - otherwise the
            // panel keeps displaying the armed button over a
            // dropped arm for one click (1.7.11).
            render(player, holder);
            return;
        } else {
            holder.picks.add(job);
        }
        render(player, holder);
    }

    /**
     * Applies the edited picks under the shared per-change rule.
     * Initial selection: every difference goes through join/leave -
     * free, uncommitted, panel stays open. Committed: the edit must
     * classify as a single change (or none) and goes through the same
     * JobBook operation the matching text command would call.
     */
    private void confirm(Player player, JobsHolder holder) {
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        LocalDate today = module.today();

        if (JobBook.inInitialSelection(data)) {
            // Leaves first, so a full set can trade members without
            // tripping the max-jobs cap mid-application.
            for (Job job : Job.values()) {
                if (data.jobs().contains(job) && !holder.picks.contains(job)) {
                    module.book().leave(player.getUniqueId(), job, today);
                }
            }
            for (Job job : Job.values()) {
                if (holder.picks.contains(job) && !data.jobs().contains(job)) {
                    module.book().join(player.getUniqueId(), job, today, module.maxJobs());
                }
            }
            module.saveAll();
            player.sendMessage(Component.text("Picks applied: " + pickNames(data) + ".",
                    NamedTextColor.GREEN));
            player.sendMessage(Component.text("Initial selection: changes stay free until you "
                    + "lock in or start earning.", NamedTextColor.GRAY));
            render(player, holder);
            return;
        }

        JobBook.SetChange change = JobBook.classifyChange(data.jobs(), holder.picks);
        switch (change.shape()) {
            case NONE -> {
                // Confirm never closes the panel (S3): it applies
                // and re-renders in both phases, so the same button
                // always leaves the player in the same place.
                player.sendMessage(Component.text(
                        "Your set already matches these picks.", NamedTextColor.GRAY));
                render(player, holder);
            }
            case MULTIPLE -> {
                player.sendMessage(Component.text("That's more than one change. The menu and "
                        + "the text commands share one rule: a single join, leave or swap "
                        + "per day - trim the edit to one change.", NamedTextColor.RED));
                render(player, holder);
            }
            case JOIN -> applyChange(player, holder,
                    module.book().join(player.getUniqueId(), change.joined(), today, module.maxJobs()),
                    "Joined " + change.joined().displayName() + ".");
            case LEAVE -> applyChange(player, holder,
                    module.book().leave(player.getUniqueId(), change.left(), today),
                    "Left " + change.left().displayName() + ".");
            case SWAP -> applyChange(player, holder,
                    module.book().swap(player.getUniqueId(), change.left(), change.joined(), today),
                    "Swapped " + change.left().displayName()
                            + " for " + change.joined().displayName() + ".");
        }
    }

    private void applyChange(Player player, JobsHolder holder,
                             JobBook.ChangeResult result, String okMessage) {
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        switch (result) {
            case OK -> {
                module.saveAll();
                player.sendMessage(Component.text(okMessage
                        + (data.jobs().isEmpty() ? "" : " Payout is now x"
                        + String.format("%.2f", module.multiplierFor(data.jobs().size())) + "."),
                        NamedTextColor.GREEN));
                player.sendMessage(Component.text(
                        "That's today's swap used - next swap after midnight.", NamedTextColor.GRAY));
                // Stay open on the applied set (S3): Confirm's exit
                // behaviour is the same in both phases now.
                render(player, holder);
            }
            case MAX_JOBS -> {
                player.sendMessage(Component.text("Only " + module.maxJobs()
                        + " jobs per person. Swap one out first.", NamedTextColor.RED));
                render(player, holder);
            }
            case SWAP_USED -> {
                player.sendMessage(Component.text(
                        "You've used today's swap; next swap after midnight.", NamedTextColor.RED));
                render(player, holder);
            }
            case ALREADY_MEMBER -> {
                player.sendMessage(Component.text(
                        "You already have that job.", NamedTextColor.RED));
                render(player, holder);
            }
            case NOT_MEMBER -> {
                player.sendMessage(Component.text(
                        "You do not have that job to change.", NamedTextColor.RED));
                render(player, holder);
            }
        }
    }

    /**
     * The GUI twin of /jobs confirm: closes the initial selection,
     * free. Behind the two-click arm (S1): the first click arms and
     * explains, the second executes.
     */
    private void lockIn(Player player, JobsHolder holder) {
        if (!holder.lockInArm.click()) {
            player.sendMessage(Component.text("Lock in? That ends the free initial "
                    + "selection for good - click 'Click again to LOCK IN' to confirm, "
                    + "or do anything else to back out.", NamedTextColor.GOLD));
            render(player, holder);
            return;
        }
        boolean closed = module.book().confirmSelection(player.getUniqueId());
        if (closed) {
            module.saveAll();
            JobBook.PlayerData data = module.book().data(player.getUniqueId());
            player.sendMessage(Component.text("Jobs chosen: " + pickNames(data)
                    + ". One swap per day from here - the day resets at midnight.",
                    NamedTextColor.GREEN));
            player.closeInventory();
        } else {
            player.sendMessage(Component.text("Your job set is already locked in. "
                    + "One swap per day; it resets at midnight.", NamedTextColor.GRAY));
            render(player, holder);
        }
    }

    private String pickNames(JobBook.PlayerData data) {
        List<String> names = new ArrayList<>();
        for (Job job : data.jobs()) names.add(job.displayName());
        return names.isEmpty() ? "none" : String.join(", ", names);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof JobsHolder) {
            event.setCancelled(true);
        }
    }

    /**
     * The un-applied-picks warning (S2, named choice: warn-and-
     * discard). Draft picks live only in the holder, so a close
     * drops them; when they differ from the live set the player is
     * told plainly that nothing was applied. Closes after a
     * successful Confirm or lock-in never warn - by then the picks
     * and the live set agree, which is exactly the test.
     */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof JobsHolder holder)) return;
        if (!(event.getPlayer() instanceof Player player)) return;
        JobBook.PlayerData data = module.book().data(player.getUniqueId());
        if (picksDiffer(holder.picks, data.jobs())) {
            player.sendMessage(Component.text("Jobs menu closed - your edited picks were "
                    + "NOT applied and have been discarded. Reopen /jobs and use Apply "
                    + "to make a change.", NamedTextColor.RED));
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
