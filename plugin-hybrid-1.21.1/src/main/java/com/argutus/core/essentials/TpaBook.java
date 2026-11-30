package com.argutus.core.essentials;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure teleport-request bookkeeping (no Bukkit types). One pending outgoing
 * request per requester and one pending incoming request per target; the
 * newest request wins. Expiry is evaluated against caller-supplied times so
 * the lifecycle is fully unit-testable.
 */
public class TpaBook {

    public record Request(UUID requester, UUID target, long createdAtMillis) {
    }

    private final Map<UUID, Request> byTarget = new HashMap<>();
    private final Map<UUID, UUID> targetByRequester = new HashMap<>();

    /** Files a request, silently replacing the requester's previous one. */
    public void request(UUID requester, UUID target, long nowMillis) {
        cancel(requester);
        Request previous = byTarget.get(target);
        if (previous != null) targetByRequester.remove(previous.requester());
        Request request = new Request(requester, target, nowMillis);
        byTarget.put(target, request);
        targetByRequester.put(requester, target);
    }

    /** The live (unexpired) request waiting for this target, if any. */
    public Optional<Request> pendingFor(UUID target, long nowMillis, long timeoutMillis) {
        Request request = byTarget.get(target);
        if (request == null) return Optional.empty();
        if (isExpired(request, nowMillis, timeoutMillis)) {
            remove(request);
            return Optional.empty();
        }
        return Optional.of(request);
    }

    /** The live (unexpired) request this requester has outstanding, if any. */
    public Optional<Request> outgoing(UUID requester, long nowMillis, long timeoutMillis) {
        UUID target = targetByRequester.get(requester);
        if (target == null) return Optional.empty();
        return pendingFor(target, nowMillis, timeoutMillis)
                .filter(request -> request.requester().equals(requester));
    }

    /** Consumes and returns the target's pending request, if still valid. */
    public Optional<Request> accept(UUID target, long nowMillis, long timeoutMillis) {
        Optional<Request> request = pendingFor(target, nowMillis, timeoutMillis);
        request.ifPresent(this::remove);
        return request;
    }

    /** Removes the target's pending request. Returns false when none existed. */
    public boolean deny(UUID target) {
        Request request = byTarget.remove(target);
        if (request == null) return false;
        targetByRequester.remove(request.requester());
        return true;
    }

    /** Removes the requester's outgoing request. Returns false when none existed. */
    public boolean cancel(UUID requester) {
        UUID target = targetByRequester.remove(requester);
        if (target == null) return false;
        byTarget.remove(target);
        return true;
    }

    /** Drops every request involving a player (used on quit). */
    public void clearPlayer(UUID player) {
        cancel(player);
        deny(player);
    }

    public static boolean isExpired(Request request, long nowMillis, long timeoutMillis) {
        return nowMillis - request.createdAtMillis() >= timeoutMillis;
    }

    private void remove(Request request) {
        byTarget.remove(request.target());
        targetByRequester.remove(request.requester());
    }
}
