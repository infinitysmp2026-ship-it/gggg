package com.pixy.bot;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Stage 10 glue: owns the TeamModel (saved in config/pixybot-teams.txt), applies team kits to new team bots, and turns
 * "a player hit my bot" into a priority threat. Everything runs on the server thread.
 */
public final class TeamManager {
    static TeamModel model = new TeamModel();
    /** set by MassSpawner for the duration of one spawn call: the bot that gets named in it joins this team */
    static String spawnTeam;
    private static final Set<UUID> KITTED = new HashSet<>();
    private static final long RETALIATE_TICKS = 20L * 60;
    private static boolean warned;

    private TeamManager() { }

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("pixybot-teams.txt"); }

    static void load() {
        try { if (Files.exists(file())) model = TeamModel.load(Files.readAllLines(file())); }
        catch (Exception e) { PixyBotMod.LOGGER.error("Could not read pixybot-teams.txt, starting without teams", e); }
    }

    static void save() {
        try { Files.write(file(), model.save()); }
        catch (Exception e) { PixyBotMod.LOGGER.error("Could not save pixybot-teams.txt", e); }
    }

    static String nameOf(Entity e) { return e instanceof ServerPlayer p ? p.getGameProfile().name() : null; }

    /** loyalty: may this bot choose this player as a target? (never a teammate) */
    static boolean mayTarget(PixyBotPlayer bot, ServerPlayer p) {
        return p != null && model.mayTarget(bot.getGameProfile().name(), p.getGameProfile().name());
    }

    static boolean enemies(Entity a, Entity b) {
        String x = nameOf(a), y = nameOf(b);
        return x != null && y != null && model.enemies(x, y);
    }

    /** called inside BotManager.spawnUnique right after the name was chosen */
    static void claimSpawn(String botName) {
        if (spawnTeam != null && model.addBot(spawnTeam, botName)) save();
    }

    static void onBotRemoved(String botName) {
        if (model.teamOf(botName) != null) { model.removeBot(botName); save(); }
        TargetBook.forgetBot(botName);
        TrackBook.forgetBot(botName);
        DuelBook.end(botName);
    }

    static void register() {
        load();
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            try { onDamage(entity, source, amount); }
            catch (RuntimeException e) { if (!warned) { warned = true; PixyBotMod.LOGGER.error("Team damage hook error (reported once)", e); } }
            return true;                                  // watches only, never vetoes
        });
    }

    /** every 20 ticks: new team bots receive their team's kit ONCE (never re-applied behind the admin's back) */
    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        Set<UUID> live = new HashSet<>();
        for (PixyBotPlayer b : BotManager.all()) {
            live.add(b.getUUID());
            if (!b.isAlive() || b.tickCount < 40 || KITTED.contains(b.getUUID())) continue;
            TeamModel.Team t = model.teamOf(b.getGameProfile().name());
            if (t == null || t.kit == null) continue;
            KitSpec k = KitManager.get(t.kit);
            KITTED.add(b.getUUID());
            if (k != null) KitManager.apply(b, k);
        }
        KITTED.retainAll(live);
    }

    /** a kit was (re)assigned by command: let the next tick() apply it to these bots */
    static void forgetKitted(String team) {
        TeamModel.Team t = model.get(team);
        if (t == null) return;
        KITTED.removeIf(id -> {
            for (PixyBotPlayer b : BotManager.all()) if (b.getUUID().equals(id) && model.allMembers(t).contains(b.getGameProfile().name().toLowerCase(java.util.Locale.ROOT))) return true;
            return false;
        });
    }

    // ---- who hit whom recently (the real leader's "current target" for team coordination)
    private static final java.util.Map<String, UUID> LAST_HIT = new java.util.HashMap<>();
    private static final java.util.Map<String, Long> LAST_HIT_TICK = new java.util.HashMap<>();

    static void noteHit(String attacker, UUID victim, long now) {
        String k = attacker.toLowerCase(java.util.Locale.ROOT);
        LAST_HIT.put(k, victim); LAST_HIT_TICK.put(k, now);
        if (LAST_HIT.size() > 256) { LAST_HIT.keySet().removeIf(n -> now - LAST_HIT_TICK.getOrDefault(n, 0L) > 200); LAST_HIT_TICK.keySet().retainAll(LAST_HIT.keySet()); }
    }
    static UUID recentHit(String attacker, long now) {
        String k = attacker.toLowerCase(java.util.Locale.ROOT);
        Long t = LAST_HIT_TICK.get(k);
        return t != null && now - t <= 200 ? LAST_HIT.get(k) : null;
    }

    /**
     * ONE damage hook for every team rule (bots AND real players on either side):
     *  - a hit between two different teams starts a war between them (cfg.autoWar), so both teams are hostile BOTH ways;
     *  - the victim's team defends it (a king / leader is defended by everyone near, with priority);
     *  - the attacker's team backs its attacker up;
     *  - a God Horn holder starts the global activation.
     * An explicit duel is isolated: none of this happens for the two duellists.
     */
    private static void onDamage(LivingEntity entity, DamageSource source, float amount) {
        if (!(entity instanceof ServerPlayer victim) || amount <= 0f) return;
        if (!(source.getEntity() instanceof ServerPlayer attacker) || attacker == victim) return;
        MinecraftServer server = PixyBotMod.SERVER;
        if (server == null) return;
        PixyConfig cfg = PixyConfig.I;
        String vn = victim.getGameProfile().name(), an = attacker.getGameProfile().name();
        if (DuelBook.dueling(vn, an)) return;                                  // duel: stays between the two

        long now = server.getTickCount();
        noteHit(an, victim.getUUID(), now);
        TeamModel.Team vt = model.teamOf(vn), at = model.teamOf(an);

        if (vt != null && at != null && vt != at && cfg.autoWar && !model.enemies(vn, an)) {
            model.startWar(vt.name, at.name);
            save();
            server.getPlayerList().broadcastSystemMessage(net.minecraft.network.chat.Component.literal(
                "WAR: " + at.name + " vs " + vt.name + " (" + an + " attacked " + vn + ")"), false);
            for (PixyBotPlayer b : BotManager.all()) {
                TeamModel.Team bt = model.teamOf(b.getGameProfile().name());
                if (bt == vt || bt == at) b.brain().requestRetarget();
            }
        }

        boolean hostile = vt != null && !model.sameTeam(vn, an) && (at == null || model.enemies(vn, an));
        if (hostile) defend(victim, attacker, now);
        if (at != null && !model.sameTeam(vn, an) && model.enemies(an, vn)) support(attacker, victim, now);

        if (victim instanceof PixyBotPlayer vb && !model.sameTeam(vn, an) && GodHorn.holds(vb)) GodHorn.activate(attacker, vb);
    }

    /** the victim's team answers `attacker`: the bot itself, nearby free teammates, and EVERYONE near a hit king / leader */
    private static void defend(ServerPlayer victim, ServerPlayer attacker, long now) {
        PixyConfig cfg = PixyConfig.I;
        String vn = victim.getGameProfile().name();
        boolean vip = model.isKingOrLeader(vn);
        if (victim instanceof PixyBotPlayer vb && !DuelBook.has(vb)) engage(vb, attacker, now);
        double r = vip ? cfg.protectRadius : cfg.assistRadius;
        for (PixyBotPlayer mate : BotManager.all()) {
            if (mate == victim || !mate.isAlive() || mate.level() != victim.level() || DuelBook.has(mate)) continue;
            if (!model.sameTeam(mate.getGameProfile().name(), vn) || mate.distanceToSqr(victim) > r * r) continue;
            if (!available(mate, attacker, vip)) continue;
            engage(mate, attacker, now);
        }
    }

    /** the attacker's team backs it up against the victim */
    private static void support(ServerPlayer attacker, ServerPlayer victim, long now) {
        PixyConfig cfg = PixyConfig.I;
        String an = attacker.getGameProfile().name();
        boolean vip = model.isKingOrLeader(an);
        double r = vip ? cfg.protectRadius : cfg.assistRadius;
        for (PixyBotPlayer mate : BotManager.all()) {
            if (mate == attacker || !mate.isAlive() || mate.level() != attacker.level() || DuelBook.has(mate)) continue;
            if (!model.sameTeam(mate.getGameProfile().name(), an) || mate.distanceToSqr(attacker) > r * r) continue;
            if (!available(mate, victim, vip)) continue;
            engage(mate, victim, now);
        }
    }

    /** may this teammate be (re)directed to `enemy`? Free bots always; busy ones only for a king / leader, and never from an explicit order */
    private static boolean available(PixyBotPlayer mate, ServerPlayer enemy, boolean vip) {
        ServerPlayer cur = mate.brain().currentTarget();
        if (cur == null) return true;
        if (cur == enemy) return false;                                        // already on it: do not reset
        return vip && mate.brain().targetSource().ordinal() <= TargetChooser.Source.WAR.ordinal();
    }

    private static void engage(PixyBotPlayer bot, ServerPlayer enemy, long now) {
        bot.brain().setRetaliation(enemy, now + RETALIATE_TICKS);
        if (!bot.isHunting()) bot.activate(HunterMode.hornCount());
    }
}
