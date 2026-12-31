package com.pixy.bot;

import java.util.*;

/**
 * Stage 9 (pure Java, no Minecraft types): the shared team plan for ONE opponent. One planner call serves every bot
 * that fights this opponent, so 100 bots do not each work out the same thing.
 *
 * Roles (re-decided every plan, with hysteresis, never permanent):
 *   ENGAGE  at most maxEngagers bots fight; they approach from different angles around the opponent
 *   FLANK   the next bots hold a spaced ring close by (ready to step in)
 *   WAIT    everyone else holds wider rings, evenly spread
 *   SUPPORT hurt bots keep away to heal
 * Engagers are rotated: after rotateTicks a bot steps back and a waiting bot steps in.
 */
public final class TacticalPlanner {
    public enum Role { ENGAGE, FLANK, WAIT, SUPPORT }

    public record BotState(UUID id, double x, double z, float health) { }
    public record Assignment(Role role, double x, double z) { }

    public static final class Params {
        public int maxEngagers = 6;
        public double engageRadius = 3.0;     // where engagers approach to
        public double ringStart = 5.5;        // first ring of holding bots
        public double ringStep = 3.0;
        public double minSpacing = 2.2;       // never closer than this on one ring
        public double supportRadius = 10.0;
        public float supportHealth = 8f;      // at or below this health a bot becomes SUPPORT
        public int rotateTicks = 240;         // 12 s
    }

    private final Params p;
    private final Map<UUID, Long> engagedSince = new HashMap<>();

    public TacticalPlanner(Params p) { this.p = p; }

    public Map<UUID, Assignment> plan(long now, double tx, double tz, List<BotState> bots) {
        Map<UUID, Assignment> out = new HashMap<>();
        Set<UUID> present = new HashSet<>();
        for (BotState b : bots) present.add(b.id());
        engagedSince.keySet().retainAll(present);

        List<BotState> support = new ArrayList<>(), cand = new ArrayList<>();
        for (BotState b : bots) (b.health() <= p.supportHealth ? support : cand).add(b);
        Comparator<BotState> byDist = Comparator.<BotState>comparingDouble(b -> d2(b, tx, tz)).thenComparing(b -> b.id());
        cand.sort(byDist);

        // ---- who engages
        int e = Math.min(p.maxEngagers, cand.size());
        List<BotState> engagers = new ArrayList<>();
        Set<UUID> expired = new HashSet<>();
        List<BotState> current = new ArrayList<>();
        for (BotState b : cand) if (engagedSince.containsKey(b.id())) current.add(b);
        current.sort(Comparator.<BotState>comparingLong(b -> engagedSince.get(b.id())).thenComparing(b -> b.id()));
        boolean othersWaiting = cand.size() > e;
        for (BotState b : current) {
            boolean old = now - engagedSince.get(b.id()) >= p.rotateTicks;
            if (old && othersWaiting) expired.add(b.id());
            else if (engagers.size() < e) engagers.add(b);
        }
        for (BotState b : cand) {                                   // fill the free places with the nearest fresh bots
            if (engagers.size() >= e) break;
            if (engagers.contains(b) || expired.contains(b.id())) continue;
            engagers.add(b);
        }
        for (BotState b : cand) {                                   // not enough fresh ones: expired bots may stay
            if (engagers.size() >= e) break;
            if (!engagers.contains(b)) engagers.add(b);
        }
        Set<UUID> engIds = new HashSet<>();
        for (BotState b : engagers) engIds.add(b.id());
        engagedSince.keySet().retainAll(engIds);
        for (BotState b : engagers) engagedSince.putIfAbsent(b.id(), now);

        ring(engagers, tx, tz, p.engageRadius, Role.ENGAGE, out, 0);

        // ---- the rest: rings, nearest first
        List<BotState> rest = new ArrayList<>();
        for (BotState b : cand) if (!engIds.contains(b.id())) rest.add(b);
        int ringNo = 0, i = 0;
        while (i < rest.size()) {
            double r = p.ringStart + ringNo * p.ringStep;
            int cap = Math.max(1, (int) Math.floor(2 * Math.PI * r / p.minSpacing));
            List<BotState> group = rest.subList(i, Math.min(rest.size(), i + cap));
            ring(group, tx, tz, r, ringNo == 0 ? Role.FLANK : Role.WAIT, out, 0);
            i += group.size();
            ringNo++;
        }

        // ---- hurt bots keep away
        support.sort(byDist);
        int s = 0, sr = 0;
        while (s < support.size()) {
            double r = p.supportRadius + sr * p.ringStep;
            int cap = Math.max(1, (int) Math.floor(2 * Math.PI * r / p.minSpacing));
            List<BotState> group = support.subList(s, Math.min(support.size(), s + cap));
            ring(group, tx, tz, r, Role.SUPPORT, out, 0);
            s += group.size();
            sr++;
        }
        return out;
    }

    public int engagedCount() { return engagedSince.size(); }

    /** Spreads the group evenly on a circle; the bot order follows the current bearing so paths do not cross. */
    private static void ring(List<BotState> group, double tx, double tz, double r, Role role, Map<UUID, Assignment> out, double extra) {
        int m = group.size();
        if (m == 0) return;
        List<BotState> sorted = new ArrayList<>(group);
        sorted.sort(Comparator.<BotState>comparingDouble(b -> bearing(b, tx, tz)).thenComparing(b -> b.id()));
        double base = bearing(sorted.get(0), tx, tz) + extra;
        for (int k = 0; k < m; k++) {
            double a = base + 2 * Math.PI * k / m;
            out.put(sorted.get(k).id(), new Assignment(role, tx + Math.cos(a) * r, tz + Math.sin(a) * r));
        }
    }

    private static double bearing(BotState b, double tx, double tz) {
        double a = Math.atan2(b.z() - tz, b.x() - tx);
        return a < 0 ? a + 2 * Math.PI : a;
    }
    private static double d2(BotState b, double tx, double tz) { double dx = b.x() - tx, dz = b.z() - tz; return dx * dx + dz * dz; }
}
