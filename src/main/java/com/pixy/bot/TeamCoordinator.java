package com.pixy.bot;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Stage 9: the ONE shared team brain. Every PixyBot is on the same team; every real player (and anything else) is an
 * opponent or neutral. Twice a second (not per bot!) it groups the hunting bots by opponent and runs ONE TacticalPlanner
 * per opponent; bots only read their own result. Runs on the server thread (END_SERVER_TICK).
 */
final class TeamCoordinator {
    static final String TEAM = "PixyBot";
    private static final int PLAN_EVERY = 10;     // ticks

    private static final TacticalPlanner.Params PARAMS = new TacticalPlanner.Params();
    private static final Map<UUID, TacticalPlanner> PLANNERS = new HashMap<>();
    private static Map<UUID, TacticalPlanner.Assignment> current = Map.of();

    private TeamCoordinator() { }

    /** Teammates (and therefore never attacked, never trolled): every bot. */
    static boolean isFriendly(Entity e) { return e instanceof ServerPlayer sp && BotManager.isBot(sp); }

    /** @return this bot's place in the team plan, or null (alone / feature off / not fighting) */
    static TacticalPlanner.Assignment assignmentFor(UUID bot) { return current.get(bot); }

    static void tick(MinecraftServer server) {
        PixyConfig cfg = PixyConfig.I;
        if (!cfg.tacticalSpreading) {
            if (!current.isEmpty()) { current = Map.of(); PLANNERS.clear(); }
            return;
        }
        if (server.getTickCount() % PLAN_EVERY != 0) return;

        PARAMS.maxEngagers = cfg.maxEngagers;
        PARAMS.rotateTicks = cfg.tacticalRotateTicks;

        Map<UUID, List<TacticalPlanner.BotState>> groups = new HashMap<>();
        Map<UUID, ServerPlayer> opponents = new HashMap<>();
        for (PixyBotPlayer b : BotManager.all()) {
            if (!b.isAlive() || !b.isHunting()) continue;
            ServerPlayer t = b.brain().currentTarget();
            if (t == null) continue;                                  // Stage 11: enemy BOTS are targets too (team vs team spreads)
            groups.computeIfAbsent(t.getUUID(), k -> new ArrayList<>())
                .add(new TacticalPlanner.BotState(b.getUUID(), b.getX(), b.getZ(), b.getHealth()));
            opponents.put(t.getUUID(), t);
        }

        Map<UUID, TacticalPlanner.Assignment> next = new HashMap<>();
        long now = server.getTickCount();
        for (var g : groups.entrySet()) {
            if (g.getValue().size() < 2) continue;                    // a lone bot just fights
            ServerPlayer t = opponents.get(g.getKey());
            TacticalPlanner pl = PLANNERS.computeIfAbsent(g.getKey(), k -> new TacticalPlanner(PARAMS));
            next.putAll(pl.plan(now, t.getX(), t.getZ(), g.getValue()));
        }
        PLANNERS.keySet().retainAll(groups.keySet());                 // fights that ended free their planner
        current = next;
    }
}
