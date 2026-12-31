package com.pixy.bot;

/**
 * Stage 9 (pure Java): how much a dropped item is worth to a bot and when a detour for it is sensible.
 * The bot picks the item with the best value-for-distance score (not just the nearest), and during a fight only
 * valuable items are worth leaving the fight for - and never when the enemy is on top of it.
 */
public final class PickupPolicy {
    private PickupPolicy() { }

    public static final double TOTEM = 90, ENCHANTED_APPLE = 80, GOLDEN_APPLE = 70, WEAPON_BASE = 60, SHIELD = 55,
        ARMOR_BASE = 50, HORN = 45, PEARL = 40, WIND_CHARGE = 35, BLOCKS = 10;

    /** Higher is better. Near items beat far ones of the same value; a far great item can still beat a near scrap. */
    public static double score(double value, double dist) { return value <= 0 ? 0 : value / (1.0 + dist * 0.6); }

    /** Upgrade value: base plus a bonus for how much better the new gear is (capped). */
    public static double upgradeValue(double base, double newScore, double oldScore) {
        return base + Math.max(0, Math.min(20, (newScore - oldScore) * 5));
    }

    /**
     * @param inFight   the bot has a live target
     * @param threatened enemy close / the bot was just hurt
     * @param value     item value (0 = not wanted)
     * @param minFightValue minimum value that is worth a detour while fighting
     */
    public static boolean worthDetour(boolean inFight, boolean threatened, double value, double minFightValue) {
        if (value <= 0) return false;
        if (!inFight) return true;
        return !threatened && value >= minFightValue;
    }
}
