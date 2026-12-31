package com.pixy.bot;

/**
 * Stage 9: which system owns a bot in this tick. Exactly ONE owner per tick (see AiArbiter), so two controllers can
 * never drive the same bot.
 */
public enum AiState {
    IDLE, ORDER, ACTING, TROLLING, ITEM_PICKUP, COMBAT, TACTICAL_POSITIONING, RETREATING;

    /** Pure Java: the fixed priority between the systems. */
    public static AiState resolve(boolean hunting, boolean hasTarget, boolean retreating, boolean tactical,
                                  boolean pickup, boolean ordered, boolean trolling, boolean acting) {
        if (hunting) {
            if (retreating) return RETREATING;
            if (!hasTarget) return pickup ? ITEM_PICKUP : IDLE;
            if (pickup) return ITEM_PICKUP;
            return tactical ? TACTICAL_POSITIONING : COMBAT;
        }
        if (ordered) return ORDER;
        if (trolling) return TROLLING;
        if (acting) return ACTING;
        return pickup ? ITEM_PICKUP : IDLE;
    }
}
