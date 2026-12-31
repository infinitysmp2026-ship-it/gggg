package com.pixy.bot;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Stage 11 glue: /pixybot track <player> [bot|all]. HUNT one player: the bots navigate to his CURRENT position with the
 * normal navigator (never his route history - that is Follow), spread out around him through the existing tactical
 * planner (TeamCoordinator groups bots by target) and fight. Independent of Follow, stoppable, ends if the player leaves.
 */
final class TrackBook {
    private static final Map<String, String> BY_BOT = new HashMap<>();   // lower-case bot -> lower-case player
    private static final Set<UUID> ARMED = new HashSet<>();               // bots that were passive before tracking

    private TrackBook() { }

    private static String k(String s) { return s.toLowerCase(Locale.ROOT); }
    static String of(String bot) { return BY_BOT.get(k(bot)); }
    static int count() { return BY_BOT.size(); }
    static String describe() {
        if (BY_BOT.isEmpty()) return "none";
        StringBuilder b = new StringBuilder();
        BY_BOT.forEach((bot, pl) -> b.append(bot).append(" -> ").append(pl).append("; "));
        return b.toString();
    }
    static void forgetBot(String bot) { BY_BOT.remove(k(bot)); }
    static void clear(String bot) { BY_BOT.remove(k(bot)); }

    /** @return how many bots started tracking; the caller reports skipped (teammates) separately */
    static int start(ServerPlayer target, java.util.List<PixyBotPlayer> bots, int[] skippedTeam) {
        int n = 0;
        for (PixyBotPlayer b : bots) {
            if (!b.isAlive()) continue;
            if (!TeamManager.mayTarget(b, target)) { skippedTeam[0]++; continue; }   // never track a teammate / own king
            String name = b.getGameProfile().name();
            DuelBook.end(name);                                  // an explicit track replaces a duel ...
            TargetBook.clear(name);                              // ... and an older manual target
            BY_BOT.put(k(name), k(target.getGameProfile().name()));
            b.brain().orders().clear(null);                      // ... and a follow / go / look order
            b.brain().requestRetarget(true);
            if (!b.isHunting()) { ARMED.add(b.getUUID()); b.activate(HunterMode.hornCount()); }
            n++;
        }
        return n;
    }

    /** stop tracking. @param bot null = every bot */
    static int stop(String bot) {
        int n = 0;
        for (String name : new ArrayList<>(BY_BOT.keySet())) {
            if (bot != null && !name.equals(k(bot))) continue;
            BY_BOT.remove(name);
            n++;
            PixyBotPlayer b = BotManager.byName(name);
            if (b == null) continue;
            b.brain().requestRetarget(true);
            if (ARMED.remove(b.getUUID()) && b.isHunting()) b.deactivate();
        }
        return n;
    }

    static void onOrder(PixyBotPlayer bot) {
        if (BY_BOT.remove(k(bot.getGameProfile().name())) != null || ARMED.contains(bot.getUUID())) {
            bot.brain().requestRetarget(true);
            if (ARMED.remove(bot.getUUID()) && bot.isHunting()) bot.deactivate();   // a new order beats tracking
        }
    }

    /** once a second: a tracked player who logged out ends his tracking (death / respawn does not: bots resume) */
    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0 || BY_BOT.isEmpty()) return;
        Set<String> gone = new HashSet<>();
        for (String pl : new HashSet<>(BY_BOT.values()))
            if (server.getPlayerList().getPlayerByName(pl) == null) gone.add(pl);
        for (String pl : gone) {
            for (String bot : new ArrayList<>(BY_BOT.keySet())) if (BY_BOT.get(bot).equals(pl)) stop(bot);
            server.getPlayerList().broadcastSystemMessage(Component.literal("Tracking of " + pl + " ended (player left)."), false);
        }
        ARMED.removeIf(id -> BotManager.all().stream().noneMatch(b -> b.getUUID().equals(id)));
    }
}
