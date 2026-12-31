package com.pixy.bot;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Stage 11 glue: records the walked route of every player that has at least one follower (and ONLY those), every 2 ticks.
 * Memory is bounded per player (PathTrail ring buffer) and a trail is deleted when nobody follows that player any more.
 */
final class RouteTrails {
    private static final FollowGroups GROUPS = new FollowGroups();
    private static final Map<UUID, PathTrail> TRAILS = new HashMap<>();
    private static final Map<UUID, ResourceKey<Level>> DIM = new HashMap<>();

    private RouteTrails() { }

    static void join(UUID player, UUID bot) { GROUPS.join(player, bot); }
    static void leave(UUID bot) { GROUPS.leave(bot); }
    static int index(UUID bot) { return GROUPS.indexOf(bot); }
    static PathTrail trail(UUID player) { return TRAILS.get(player); }

    static void tick(MinecraftServer server) {
        long t = server.getTickCount();
        if (t % 20 == 0) {                                           // housekeeping once a second
            Set<UUID> live = new HashSet<>();
            for (PixyBotPlayer b : BotManager.all()) live.add(b.getUUID());
            GROUPS.retainBots(live);
            TRAILS.keySet().retainAll(GROUPS.followedPlayers());
            DIM.keySet().retainAll(GROUPS.followedPlayers());
        }
        if (t % 2 != 0 || GROUPS.followedPlayers().isEmpty()) return;
        for (UUID id : GROUPS.followedPlayers()) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive()) continue;
            PathTrail tr = TRAILS.computeIfAbsent(id, k -> new PathTrail(PixyConfig.I.trailMaxLen));
            ResourceKey<Level> dim = p.level().dimension();
            ResourceKey<Level> old = DIM.put(id, dim);
            if (old != null && !old.equals(dim)) tr.clear();         // other dimension: the old route can not be walked
            tr.add(p.getX(), p.getY(), p.getZ());
        }
    }
}
