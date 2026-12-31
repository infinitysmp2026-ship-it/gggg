package com.pixy.bot;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Stage 10: the ONE target-selection point (see TargetChooser for the priority order). BotBrain.findTarget() asks it first.
 * Loads (bots per target) are counted once per tick and shared, so 100 bots do not each recount 100 bots.
 */
final class TargetDirector {
    private static long loadTick = -1;
    private static final Map<UUID, Integer> LOADS = new HashMap<>();

    private TargetDirector() { }

    private static Map<UUID, Integer> loads(MinecraftServer s) {
        long t = s.getTickCount();
        if (t != loadTick) {
            loadTick = t;
            LOADS.clear();
            for (PixyBotPlayer b : BotManager.all()) {
                ServerPlayer tg = b.isAlive() && b.isHunting() ? b.brain().currentTarget() : null;
                if (tg != null) LOADS.merge(tg.getUUID(), 1, Integer::sum);
            }
        }
        return LOADS;
    }

    /** a target must be alive, in the list of online players, in the bot's level, and never a teammate */
    static boolean usable(PixyBotPlayer bot, ServerPlayer p) {
        return p != null && p != bot && p.isAlive() && !p.isRemoved() && !p.isSpectator() && !p.isCreative()
            && p.level() == bot.level()
            && bot.botServer().getPlayerList().getPlayer(p.getUUID()) == p        // logged out = stale reference
            && (TeamManager.mayTarget(bot, p) || DuelBook.dueling(bot, p));     // an explicit duel lifts loyalty for that pair only
    }

    /** @return the chosen target (null = none) and records why on the brain */
    static ServerPlayer choose(PixyBotPlayer bot, BotBrain brain, PixyConfig cfg) {
        MinecraftServer srv = bot.botServer();
        String me = bot.getGameProfile().name();

        // 0. explicit duel (/pixybot duel): the named opponent, nobody else
        ServerPlayer duel = null;
        String dn = DuelBook.opponentOf(bot);
        if (dn != null) { ServerPlayer p = srv.getPlayerList().getPlayerByName(dn); if (usable(bot, p)) duel = p; }

        // 0b. tracking (/pixybot track): hunt one player at his CURRENT position
        ServerPlayer track = null;
        String tn = TrackBook.of(me);
        if (tn != null) { ServerPlayer p = srv.getPlayerList().getPlayerByName(tn); if (usable(bot, p)) track = p; }

        // 1. retaliation: the player who hit me is a priority threat
        ServerPlayer retal = brain.retaliationTarget();
        if (retal != null && !(srv.getTickCount() < brain.retaliationUntil() && usable(bot, retal))) { brain.clearRetaliation(); retal = null; }

        // 2. manual "add targeting" (bot-specific, or "all bots")
        ServerPlayer manual = null;
        String mn = TargetBook.of(me);
        if (mn != null) {
            ServerPlayer p = srv.getPlayerList().getPlayerByName(mn);
            if (p != null && usable(bot, p)) manual = p;
        }

        double rangeSq = cfg.huntRange * 0.95 * cfg.huntRange * 0.95;      // pick inside 95 %, drop beyond 100 %: no flicker at the edge
        Map<UUID, Integer> load = loads(srv);
        List<TargetDistributor.Cand> war = new ArrayList<>(), people = new ArrayList<>();
        Map<UUID, ServerPlayer> byId = new HashMap<>();
        boolean atWar = TeamManager.model.atWarAny(me);
        if (atWar || cfg.peopleKill) {
            for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
                if (!usable(bot, p)) continue;
                double d2 = bot.distanceToSqr(p);
                if (d2 > rangeSq) continue;
                boolean isEnemy = atWar && TeamManager.enemies(bot, p);
                boolean isPerson = cfg.peopleKill && !BotManager.isBot(p);
                if (!isEnemy && !isPerson) continue;
                var c = new TargetDistributor.Cand(p.getUUID(), Math.sqrt(d2), bot.hasLineOfSight(p), load.getOrDefault(p.getUUID(), 0));
                byId.put(p.getUUID(), p);
                if (isEnemy) war.add(c);
                if (isPerson) people.add(c);
            }
        }
        UUID w = TargetDistributor.pick(war), pe = TargetDistributor.pick(people);
        UUID lead = leaderTarget(bot, srv);                                  // the team's leader / king is fighting this one: join in
        if (lead != null && war.stream().anyMatch(c -> c.id().equals(lead))) w = lead;
        TargetChooser.Choice ch = TargetChooser.choose(null, null, duel == null ? null : duel.getUUID(),
            retal == null ? null : retal.getUUID(), manual == null ? null : manual.getUUID(),
            track == null ? null : track.getUUID(), w, pe);
        if (ch.target() == null) return null;
        brain.noteSource(ch.source());
        if (duel != null && ch.target().equals(duel.getUUID())) return duel;
        if (track != null && ch.target().equals(track.getUUID())) return track;
        if (retal != null && ch.target().equals(retal.getUUID())) return retal;
        if (manual != null && ch.target().equals(manual.getUUID())) return manual;
        return byId.get(ch.target());
    }

    /** @return true if the bot should drop its current target and look again (out of range, war over, rebalancing, forced) */
    static boolean shouldDrop(PixyBotPlayer bot, BotBrain brain, ServerPlayer target, PixyConfig cfg) {
        TargetChooser.Source src = brain.targetSource();
        if (brain.consumeForce() && src != TargetChooser.Source.DUEL) return true;                                  // explicit new command
        if (brain.consumeRetarget() && src.ordinal() < TargetChooser.Source.RETALIATION.ordinal()
                && src != TargetChooser.Source.TRACK) return true;                                                  // a higher source appeared
        if (src == TargetChooser.Source.DUEL && !DuelBook.dueling(bot, target)) return true;                        // the duel ended
        if (src == TargetChooser.Source.TRACK && !target.getGameProfile().name().equalsIgnoreCase(
                String.valueOf(TrackBook.of(bot.getGameProfile().name())))) return true;                            // tracking stopped
        double d2 = bot.distanceToSqr(target);
        if ((src == TargetChooser.Source.PEOPLE || src == TargetChooser.Source.WAR) && !TargetDistributor.inRange(d2, cfg.huntRange)) return true;
        if (src == TargetChooser.Source.WAR && !TeamManager.enemies(bot, target)) return true;                       // the war ended
        if (src == TargetChooser.Source.PEOPLE && !cfg.peopleKill) return true;
        if (src == TargetChooser.Source.MANUAL && !target.getGameProfile().name().equalsIgnoreCase(
                String.valueOf(TargetBook.of(bot.getGameProfile().name())))) return true;                              // assignment was cleared
        if ((src == TargetChooser.Source.PEOPLE || src == TargetChooser.Source.WAR) && brain.rebalanceDue()) {
            Map<UUID, Integer> load = loads(bot.botServer());
            int cur = load.getOrDefault(target.getUUID(), 0), lightest = cur;
            for (ServerPlayer p : bot.botServer().getPlayerList().getPlayers()) {
                if (p == target || !usable(bot, p) || BotManager.isBot(p) != BotManager.isBot(target)) continue;
                if (!TargetDistributor.inRange(bot.distanceToSqr(p), cfg.huntRange * 0.95)) continue;
                lightest = Math.min(lightest, load.getOrDefault(p.getUUID(), 0));
            }
            return TargetDistributor.shouldRebalance(cur, lightest, Math.sqrt(d2));
        }
        return false;
    }

    /** what the leader / king of this bot's team is attacking right now (bot leader: its target; real leader: last hit) */
    private static UUID leaderTarget(PixyBotPlayer bot, MinecraftServer srv) {
        TeamModel.Team team = TeamManager.model.teamOf(bot.getGameProfile().name());
        if (team == null) return null;
        for (String lname : new String[]{team.king, team.leader}) {
            if (lname == null || lname.equalsIgnoreCase(bot.getGameProfile().name())) continue;
            ServerPlayer lp = srv.getPlayerList().getPlayerByName(lname);
            if (lp == null) continue;
            if (lp instanceof PixyBotPlayer lb) {
                ServerPlayer t = lb.brain().currentTarget();
                if (t != null) return t.getUUID();
            } else {
                UUID u = TeamManager.recentHit(lname, srv.getTickCount());
                if (u != null) return u;
            }
        }
        return null;
    }
}
