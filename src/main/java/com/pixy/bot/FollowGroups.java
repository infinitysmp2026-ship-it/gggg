package com.pixy.bot;

import java.util.*;

/**
 * Stage 11 (pure logic): which bots follow which player, in the order they joined. The index decides the slot
 * (index 0 = first behind the player). Order is stable: nobody changes places by itself.
 */
public final class FollowGroups {
    private final Map<UUID, List<UUID>> byPlayer = new LinkedHashMap<>();
    private final Map<UUID, UUID> playerOf = new HashMap<>();

    public void join(UUID player, UUID bot) {
        leave(bot);
        byPlayer.computeIfAbsent(player, k -> new ArrayList<>()).add(bot);
        playerOf.put(bot, player);
    }

    public void leave(UUID bot) {
        UUID p = playerOf.remove(bot);
        if (p == null) return;
        List<UUID> l = byPlayer.get(p);
        if (l != null) { l.remove(bot); if (l.isEmpty()) byPlayer.remove(p); }
    }

    /** @return slot index of this bot among its player's followers, or -1 */
    public int indexOf(UUID bot) {
        UUID p = playerOf.get(bot);
        return p == null ? -1 : byPlayer.get(p).indexOf(bot);
    }

    public Set<UUID> followedPlayers() { return Collections.unmodifiableSet(byPlayer.keySet()); }
    public int followers(UUID player) { List<UUID> l = byPlayer.get(player); return l == null ? 0 : l.size(); }
    public void retainBots(Set<UUID> alive) { for (UUID b : new ArrayList<>(playerOf.keySet())) if (!alive.contains(b)) leave(b); }
}
