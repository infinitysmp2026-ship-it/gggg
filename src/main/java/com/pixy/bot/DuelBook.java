package com.pixy.bot;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Stage 11 glue: explicit one-on-one duels (/pixybot duel | fight). A duel only concerns the two named entities: it does
 * not start a team war, does not wake other bots, and it lifts team protection ONLY between these two (see
 * TargetDirector.usable and the damage rule in PixyBotMod). It ends by itself when one side is gone.
 */
final class DuelBook {
    private static final DuelModel MODEL = new DuelModel();
    private static final Set<UUID> ARMED_BY_DUEL = new HashSet<>();   // bots that were passive before the duel

    private DuelBook() { }

    static boolean dueling(String a, String b) { return a != null && b != null && MODEL.dueling(a, b); }
    static boolean dueling(Entity a, Entity b) { return dueling(TeamManager.nameOf(a), TeamManager.nameOf(b)); }
    static boolean has(PixyBotPlayer bot) { return MODEL.has(bot.getGameProfile().name()); }
    static String opponentOf(PixyBotPlayer bot) { return MODEL.opponentOf(bot.getGameProfile().name()); }

    /** @return an error text, or null on success */
    static String start(ServerPlayer a, ServerPlayer b) {
        if (a == b) return "A duel needs two different fighters.";
        boolean ab = a instanceof PixyBotPlayer, bb = b instanceof PixyBotPlayer;
        if (!ab && !bb) return "At least one fighter must be a bot (bots can not control real players).";
        String an = a.getGameProfile().name(), bn = b.getGameProfile().name();
        boolean started = ab && bb ? MODEL.start(an, bn) : MODEL.startOneSided(ab ? an : bn, ab ? bn : an);
        if (!started) return "Could not start that duel.";
        for (ServerPlayer p : new ServerPlayer[]{a, b}) {
            if (!(p instanceof PixyBotPlayer bot)) continue;
            TrackBook.clear(bot.getGameProfile().name());           // an explicit duel replaces tracking
            bot.brain().requestRetarget(true);
            if (!bot.isHunting()) { ARMED_BY_DUEL.add(bot.getUUID()); bot.activate(HunterMode.hornCount()); }
        }
        return null;
    }
    /** ends every duel of this name; bots armed only for the duel go back to their normal routine */
    static List<String> end(String name) {
        List<String> ended = MODEL.end(name);
        for (String n : ended) {
            PixyBotPlayer bot = BotManager.byName(n);
            if (bot == null) continue;
            bot.brain().requestRetarget(true);
            if (ARMED_BY_DUEL.remove(bot.getUUID()) && bot.isHunting()) bot.deactivate();
        }
        return ended;
    }

    static int endAll() {
        int n = MODEL.size();
        for (String s : new ArrayList<>(MODEL.names())) end(s);
        return n;
    }

    /** a new explicit order (look / go / follow) replaces a running duel of that bot */
    static void onOrder(PixyBotPlayer bot) {
        String n = bot.getGameProfile().name();
        TrackBook.onOrder(bot);
        if (MODEL.has(n) || ARMED_BY_DUEL.contains(bot.getUUID())) end(n);
    }

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0 || MODEL.size() == 0) return;
        for (String n : new ArrayList<>(MODEL.names())) {
            if (!MODEL.has(n)) continue;
            ServerPlayer me = server.getPlayerList().getPlayerByName(n);
            ServerPlayer other = server.getPlayerList().getPlayerByName(MODEL.opponentOf(n));
            boolean gone = me == null || other == null || !me.isAlive() || !other.isAlive() || me.isRemoved() || other.isRemoved();
            if (!gone) continue;
            String shown = me == null || !me.isAlive() ? n : MODEL.opponentOf(n);
            end(n);
            server.getPlayerList().broadcastSystemMessage(Component.literal("Duel over (" + shown.toLowerCase(Locale.ROOT) + " is out)."), false);
        }
        ARMED_BY_DUEL.removeIf(id -> BotManager.all().stream().noneMatch(b -> b.getUUID().equals(id)));
    }
}
