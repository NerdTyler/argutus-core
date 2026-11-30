package com.argutus.core.module;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * One-question chat capture for the chest GUIs (house interface law:
 * a GUI leg must reach everything the text leg reaches, including the
 * operations whose input is free text - a home name, a message, a
 * blueprint's capture name).
 *
 * {@link #ask} closes over the player's next chat message: the message
 * is swallowed (never broadcast), and the callback runs on the main
 * thread with the typed text, or null when the player types "cancel",
 * quits, or lets the prompt expire (60 seconds). Asking a second
 * question replaces the first.
 *
 * The GUI-flow fix pass (1.7.9) hardened the capture pattern the wave
 * shares - visible armed state, a working cancel, an expiry, and
 * nothing armed surviving a relog:
 *
 * - ONE prompt is armed per player across ALL instances. Each module
 *   owns an instance, but the claim on a player is global (the static
 *   CLAIM map): a new ask anywhere displaces the pending prompt of
 *   any other instance - its callback is dropped, never fired, and
 *   the player is told the earlier prompt was replaced. Only the
 *   claiming instance's chat handler may consume the answer, so one
 *   typed line can never fire two modules' callbacks (audit S5).
 * - Expiry is no longer a dead end: it answers the callback with
 *   null, exactly like "cancel", so the caller's flow reopens its
 *   menu, and the expiry message says so (audit S4).
 * - Prompts live only in memory and are dropped on quit, so nothing
 *   stays armed across a relog.
 */
public final class ChatPrompt implements Listener {

    private static final long EXPIRY_TICKS = 60 * 20L;

    /**
     * The global per-player claim: which instance's prompt is armed
     * for a player. Static on purpose - the arbitration is between
     * instances, so the map cannot live on any one of them.
     */
    private static final Map<UUID, ChatPrompt> CLAIM = new ConcurrentHashMap<>();

    private final Plugin plugin;
    private final Map<UUID, Consumer<String>> pending = new ConcurrentHashMap<>();

    public ChatPrompt(Plugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------- claim arbitration

    /**
     * Claims the player's prompt slot for {@code self}, displacing
     * any other instance's pending prompt (dropped, never fired).
     * Returns the displaced instance, or null when the slot was free
     * or already {@code self}'s. Pure map arbitration - pinnable
     * without a server.
     */
    static ChatPrompt claim(UUID playerId, ChatPrompt self) {
        ChatPrompt previous = CLAIM.put(playerId, self);
        if (previous == null || previous == self) return null;
        previous.pending.remove(playerId);
        return previous;
    }

    /** Whether {@code self} currently holds the player's prompt slot. */
    static boolean ownsClaim(UUID playerId, ChatPrompt self) {
        return CLAIM.get(playerId) == self;
    }

    /** Releases the player's slot, but only if {@code self} holds it. */
    static void releaseClaim(UUID playerId, ChatPrompt self) {
        CLAIM.remove(playerId, self);
    }

    // ---------------------------------------------------------------- ask

    /**
     * Asks {@code question} in chat and captures the player's next chat
     * message for {@code callback} (null answer = cancelled/expired).
     */
    public void ask(Player player, String question, Consumer<String> callback) {
        UUID id = player.getUniqueId();
        ChatPrompt displaced = claim(id, this);
        pending.put(id, callback);
        if (displaced != null) {
            player.sendMessage(Component.text(
                    "Your earlier prompt was replaced by this one.", NamedTextColor.GRAY));
        }
        player.sendMessage(Component.text(question, NamedTextColor.GOLD));
        player.sendMessage(Component.text("Type your answer in chat, or 'cancel' to give up.",
                NamedTextColor.GRAY));
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            // Expire only if this exact prompt is still the pending one.
            if (pending.get(id) == callback) {
                pending.remove(id);
                releaseClaim(id, this);
                if (player.isOnline()) {
                    player.sendMessage(Component.text(
                            "That prompt expired - back to the menu.", NamedTextColor.GRAY));
                    // Expiry answers like a cancel: the caller's flow
                    // reopens its menu instead of dead-ending (S4).
                    callback.accept(null);
                }
            }
        }, EXPIRY_TICKS);
    }

    @EventHandler
    public void onChat(AsyncChatEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (!ownsClaim(id, this)) {
            // Not this instance's prompt. A stale entry of our own can
            // only be a displaced one - drop it silently and let the
            // claiming instance's handler consume the message.
            pending.remove(id);
            return;
        }
        Consumer<String> callback = pending.remove(id);
        if (callback == null) return;
        releaseClaim(id, this);
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            callback.accept(text.equalsIgnoreCase("cancel") || text.isEmpty() ? null : text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        pending.remove(id);
        releaseClaim(id, this);
    }
}
