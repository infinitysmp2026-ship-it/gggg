package com.pixy.bot;

import java.util.Locale;

/**
 * PvP difficulty (pure logic). Levels differ ONLY in decisions and execution quality - reaction time, how patiently the
 * attack cooldown is respected, how often a critical hit is attempted and how well the jump is timed, misses, pauses,
 * movement. Damage, health and every vanilla rule are identical for all levels. MEDIUM is the default.
 */
public enum PvpSkill {
    //          crit  thrMin thrMax reactMin reactMax jitter miss  pauseMin pauseMax invuln strafeMin strafeMax still backoffD2 block impatient
    EXTREME(    0.95, 0.97,  1.00,  0,       1,       0,     0.00, 0,       0,       true,  8,        18,       0.00,  2.25,     1.00,  0.00),
    HIGHER(     0.75, 0.92,  1.00,  1,       2,       1,     0.04, 0,       2,       true,  10,       26,       0.15,  2.25,     0.80,  0.00),
    MEDIUM(     0.30, 0.72,  1.00,  3,       8,       3,     0.18, 2,       14,      false, 20,       50,       0.35,  1.44,     0.40,  0.20);

    public final double critChance;        // chance that a cycle is planned as a jump-crit attempt
    public final double thrMin, thrMax;    // attack-cooldown level (0..1) at which it attacks (below 1.0 = a weaker hit, legit mechanic)
    public final int reactMin, reactMax;   // ticks between "ready" and the attack
    public final int jitter;               // +/- ticks of error when timing the jump
    public final double missChance;        // swings that do not connect (swing animation only)
    public final int pauseMin, pauseMax;   // idle ticks after an attack
    public final boolean respectsInvuln;   // waits while the target is invulnerable from a hit
    public final int strafeMin, strafeMax; // ticks between strafe changes
    public final double stillChance;       // chance that a strafe change means "stand still"
    public final double backoffD2;         // backs away when closer than sqrt(this) blocks
    public final double blockChance;       // how eagerly a shield is raised
    public final double impatient;         // chance of an eager swing before the cooldown is full (a weaker hit)

    PvpSkill(double crit, double tMin, double tMax, int rMin, int rMax, int jit, double miss, int pMin, int pMax,
             boolean inv, int sMin, int sMax, double still, double back, double block, double imp) {
        critChance = crit; thrMin = tMin; thrMax = tMax; reactMin = rMin; reactMax = rMax; jitter = jit; missChance = miss;
        pauseMin = pMin; pauseMax = pMax; respectsInvuln = inv; strafeMin = sMin; strafeMax = sMax; stillChance = still;
        backoffD2 = back; blockChance = block; impatient = imp;
    }

    public static final PvpSkill DEFAULT = MEDIUM;

    /** accepts extreme|higher|medium or 1|2|3; anything else -> MEDIUM */
    public static PvpSkill parse(String s) {
        if (s == null) return DEFAULT;
        switch (s.trim().toLowerCase(Locale.ROOT)) {
            case "extreme", "1", "level1" -> { return EXTREME; }
            case "higher", "2", "level2" -> { return HIGHER; }
            default -> { return MEDIUM; }
        }
    }

    public static boolean isValid(String s) {
        if (s == null) return false;
        return switch (s.trim().toLowerCase(Locale.ROOT)) { case "extreme", "1", "higher", "2", "medium", "3" -> true; default -> false; };
    }

    public int level() { return this == EXTREME ? 1 : this == HIGHER ? 2 : 3; }
}
