package com.pixy.bot;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Stage 10: manual "add targeting" assignments (bot name -> player name). Kept in memory; cleaned when a bot goes away. */
final class TargetBook {
    private static final Map<String, String> BY_BOT = new HashMap<>();   // lower-case bot -> lower-case player
    private static String all;                                           // lower-case player every bot attacks, or null

    private TargetBook() { }

    private static String k(String s) { return s.toLowerCase(Locale.ROOT); }

    static void assign(String bot, String player) { BY_BOT.put(k(bot), k(player)); }
    static void assignAll(String player) { all = k(player); }
    static void clear(String bot) { BY_BOT.remove(k(bot)); }
    static void clearAll() { BY_BOT.clear(); all = null; }
    static void forgetBot(String bot) { BY_BOT.remove(k(bot)); }

    /** the player name this bot must attack, or null (a bot-specific assignment beats the "all" one) */
    static String of(String bot) { String p = BY_BOT.get(k(bot)); return p != null ? p : all; }

    static int count() { return BY_BOT.size() + (all != null ? 1 : 0); }
    static String describe() {
        StringBuilder b = new StringBuilder();
        BY_BOT.forEach((bot, pl) -> b.append(bot).append(" -> ").append(pl).append("; "));
        if (all != null) b.append("all bots -> ").append(all);
        return b.length() == 0 ? "none" : b.toString();
    }
}
