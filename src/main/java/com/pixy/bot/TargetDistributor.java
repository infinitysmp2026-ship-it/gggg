package com.pixy.bot;

import java.util.*;

/**
 * Stage 10 (pure logic): spreads bots over several possible targets instead of "everybody takes the nearest".
 * score = distance + loadWeight * (bots already on that target) + (no line of sight ? hiddenPenalty : 0). Lowest wins.
 * Existing targets are sticky: a bot only gives up a valid target when rebalancing is clearly worth it.
 */
public final class TargetDistributor {
    public record Cand(UUID id, double dist, boolean visible, int load) { }

    public static final double LOAD_WEIGHT = 24.0;     // one extra attacker "costs" 24 blocks of distance
    public static final double HIDDEN_PENALTY = 12.0;
    public static final int REBALANCE_GAP = 3;         // current target must carry 3+ more bots than the lightest one
    public static final double REBALANCE_MIN_DIST = 6.0;   // a bot already fighting in melee is never pulled away

    private TargetDistributor() { }

    public static double score(Cand c) {
        return c.dist() + LOAD_WEIGHT * c.load() + (c.visible() ? 0 : HIDDEN_PENALTY);
    }

    /** @return the best candidate id, or null if none. Ties break by smaller id so results are deterministic. */
    public static UUID pick(List<Cand> cands) {
        Cand best = null;
        for (Cand c : cands) {
            if (best == null) { best = c; continue; }
            double a = score(c), b = score(best);
            if (a < b - 1e-9 || (Math.abs(a - b) <= 1e-9 && c.id().compareTo(best.id()) < 0)) best = c;
        }
        return best == null ? null : best.id();
    }

    /** Should a bot that currently has `current` look for another target? (only when badly lopsided) */
    public static boolean shouldRebalance(int currentLoad, int lightestLoad, double distToCurrent) {
        return distToCurrent > REBALANCE_MIN_DIST && currentLoad - lightestLoad >= REBALANCE_GAP;
    }

    /** Range rule: a target further away than the hunting range is dropped. */
    public static boolean inRange(double distSq, double range) { return distSq <= range * range; }
}
