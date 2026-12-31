package com.pixy.bot;

import java.util.Random;

/**
 * Decides, tick by tick, when ONE bot jumps and when it swings (pure logic, no Minecraft types). It only chooses WHEN
 * to use the normal vanilla actions; the hit itself, its damage and any critical bonus are computed by Minecraft.
 *
 * Why the old timing lost damage: it locked jumping for 20 ticks while a sword is ready every 12.5, and started the
 * jump at a fixed cooldown level whatever the weapon. Here the jump is started so that the FALL begins just as the
 * cooldown completes (vanilla: crit needs fallDistance > 0, not on ground, cooldown > 90 %, not sprinting).
 */
public final class AttackPlanner {
    public enum Action { NONE, JUMP, SWING, SWING_AIR }

    public record In(float strength, float cooldownTicks, boolean grounded, boolean falling, boolean inReach,
                     boolean canCrit, boolean opportunity, boolean targetInvulnerable) { }

    /** ticks from the jump input until fallDistance > 0 (vanilla jump: rises 5 ticks, falls from tick 6, fallDistance counts from tick 7; the crit window is ticks 8-12) */
    public static final int JUMP_TO_FALL = 8;
    private static final int JUMP_LOCK = 14;        // one jump lasts ~12 ticks: never jump again mid-air
    private static final int PATIENCE = 16;         // give up the crit plan after this many ready ticks

    private final Random rnd;
    private PvpSkill skill = PvpSkill.DEFAULT;

    private boolean planned, wantCrit, jumped;
    private double thr;
    private int reaction, jitter, pause, jumpLock, readyTicks;

    public AttackPlanner(long seed) { rnd = new Random(seed ^ 0xA77ACCL); }

    public void setSkill(PvpSkill s) { skill = s; }
    public PvpSkill skill() { return skill; }
    public void reset() { planned = false; jumped = false; readyTicks = 0; }

    private int between(int a, int b) { return b <= a ? a : a + rnd.nextInt(b - a + 1); }

    private void plan(In in) {
        planned = true;
        jumped = false;
        readyTicks = 0;
        wantCrit = in.canCrit() && !in.opportunity() && rnd.nextDouble() < skill.critChance;
        thr = skill.thrMin + rnd.nextDouble() * (skill.thrMax - skill.thrMin);
        reaction = between(skill.reactMin, skill.reactMax);
        jitter = between(-skill.jitter, skill.jitter);
        if (rnd.nextDouble() < skill.impatient) {            // an eager swing: no crit plan, swings before the cooldown is full
            wantCrit = false;
            thr = 0.55 + rnd.nextDouble() * 0.35;
            reaction = 0;
        }
    }

    public Action decide(In in) {
        if (jumpLock > 0) jumpLock--;
        if (pause > 0) pause--;
        if (!in.inReach()) { reset(); return Action.NONE; }
        if (!planned) plan(in);

        // ---- start the jump so that the fall begins when the cooldown completes
        if (wantCrit && !jumped && in.grounded() && jumpLock == 0) {
            double remaining = in.cooldownTicks() * (1.0 - in.strength());
            if (remaining <= JUMP_TO_FALL + jitter) { jumped = true; jumpLock = JUMP_LOCK; return Action.JUMP; }
        }
        if (pause > 0) return Action.NONE;
        if (in.strength() < thr) { readyTicks = 0; return Action.NONE; }
        if (in.targetInvulnerable() && skill.respectsInvuln) return Action.NONE;

        readyTicks++;
        if (wantCrit) {
            if (in.falling() && in.strength() >= 0.92f) {                  // inside the crit window
                if (readyTicks <= reaction) return Action.NONE;            // a slow player lets the short window pass
                return attack();
            }
            if (!in.grounded()) return Action.NONE;                        // still rising: wait for the fall
            if (!jumped && jumpLock == 0) { jumped = true; jumpLock = JUMP_LOCK; return Action.JUMP; }   // late: jump now
            if (readyTicks > PATIENCE) wantCrit = false;                   // window lost: hit normally
            return Action.NONE;
        }
        if (readyTicks <= reaction) return Action.NONE;
        return attack();
    }

    private Action attack() {
        boolean miss = rnd.nextDouble() < skill.missChance;
        planned = false;
        pause = between(skill.pauseMin, skill.pauseMax);
        return miss ? Action.SWING_AIR : Action.SWING;
    }
}
