package com.pixy.bot;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

import java.util.UUID;

/**
 * Stage 9: playful trolling of ONE bot against ONE real player (the one who gave the command). Movement uses the
 * existing navigator; the sequence comes from TrollScript. It is an add-on to the passive routine: a horn (hunt) or a
 * newer look / go / follow order cancels it, and when it ends the bot re-homes and the normal idle routine continues.
 * Bots are friendly: a bot (or any teammate) can never be the target.
 */
final class TrollSystem {
    private final PixyBotPlayer bot;
    private final BotNavigator nav;
    private final TrollScript script;
    private UUID target;
    private boolean active, los;
    private int losAge;

    TrollSystem(PixyBotPlayer bot, BotNavigator nav, long seed) {
        this.bot = bot;
        this.nav = nav;
        this.script = new TrollScript(seed);
    }

    boolean active() { return active; }

    /** @return false if the player may not be trolled (a teammate) */
    boolean start(ServerPlayer p) {
        if (TeamCoordinator.isFriendly(p)) return false;
        nav.reset();
        bot.setShiftKeyDown(false);
        target = p.getUUID();
        script.reset();
        active = true;
        return true;
    }

    /** Command "trolling stop": the bot goes back to its normal routine around where it stands now. */
    boolean stop() {
        if (!active) return false;
        cancel();
        nav.reset();
        bot.setSprinting(false);
        bot.rehome();
        return true;
    }

    /** Something with higher priority took over (horn, a newer order): just let go. */
    void cancel() { active = false; target = null; }

    /** @return true while trolling owns the bot this tick */
    boolean tick(PixyConfig cfg) {
        if (!active) return false;
        if (!bot.isAlive()) { cancel(); return false; }
        ServerPlayer p = target == null ? null : bot.botServer().getPlayerList().getPlayer(target);
        if (p == null || !p.isAlive() || p.isRemoved() || p.isSpectator()) { stop(); return false; }   // target gone: back to normal
        if (p.level() != bot.level() || bot.isUsingItem()) return true;                                // wait

        double dist = bot.distanceTo(p);
        bot.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition());
        bot.setYHeadRot(bot.getYRot());
        if (--losAge <= 0) { losAge = 5; los = bot.hasLineOfSight(p); }

        double yaw = Math.toRadians(bot.getYRot());
        boolean backBlocked = !nav.hasGroundAt(bot.getX() + Math.sin(yaw) * 0.9, bot.getZ() - Math.cos(yaw) * 0.9);
        boolean ready = bot.getAttackStrengthScale(0.5f) >= 0.95f;
        boolean canHurt = p.getHealth() > cfg.trollMinHealth;
        script.tick(dist, ready && los, canHurt, backBlocked);

        if (script.moveToward) nav.moveToEntity(p, script.sprint, los);
        if (script.back && !backBlocked) bot.zza = -0.8f;
        if (script.strafe != 0) {
            double lx = Math.cos(yaw) * script.strafe, lz = Math.sin(yaw) * script.strafe;
            if (nav.hasGroundAt(bot.getX() + lx * 0.9, bot.getZ() + lz * 0.9)) bot.xxa = script.strafe * 0.6f;
        }
        if (script.hop && bot.onGround()) bot.jumpFromGround();
        if (script.hit) {                                           // a real, cooldown-timed hit with the normal swing
            bot.swing(InteractionHand.MAIN_HAND);
            bot.attack(p);
            bot.resetAttackStrengthTicker();
        }
        return true;
    }
}
