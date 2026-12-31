import com.pixy.bot.*;
import java.util.*;

/** Stage 11 pure-logic tests: leaders / bot kings, duels, route trail, route-follow simulation, follow groups. */
public class Stage11Test {
    static int checks = 0, fails = 0;
    static void ok(boolean c, String m) { checks++; if (!c) { fails++; System.out.println("FAIL: " + m); } }
    static UUID id(int n) { return new UUID(0, n); }

    public static void main(String[] a) {
        leaders(); duels(); chooser(); trail(); groups(); routeSim(); routeSimStopsAndCorners(); lostAndTeleport(); memory();
        System.out.println(fails == 0 ? "ALL STAGE 11 LOGIC TESTS PASSED (" + checks + " checks)" : fails + " FAILED of " + checks);
        if (fails > 0) System.exit(1);
    }

    static void leaders() {
        TeamModel m = new TeamModel(); m.create("Red"); m.create("Blue");
        for (int i = 0; i < 5; i++) { m.addBot("Red", "R" + i); m.addBot("Blue", "B" + i); }
        ok(m.setKing("Red", "R0"), "a BOT can be king");
        ok(m.teamOf("R0").name.equals("Red") && m.get("Red").king.equals("r0"), "bot king is a team member");
        ok(m.setLeader("Red", "R1") && m.get("Red").leader.equals("r1") && m.get("Red").bots.contains("r1"), "bot leader stays a member");
        ok(m.setLeader("Red", "RealPlayer") && m.teamOf("realplayer").name.equals("Red"), "a real player can lead");
        ok(!m.setLeader("Nope", "x") && !m.setLeader("Red", "bad name"), "bad leader refused");
        ok(m.isKingOrLeader("R0") && m.isKingOrLeader("RealPlayer") && !m.isKingOrLeader("R2"), "role query");
        ok(m.allMembers(m.get("Red")).containsAll(List.of("r0", "r1", "r2", "r3", "r4", "realplayer")), "allMembers includes king + leader");
        ok(!m.mayTarget("R3", "R0") && !m.mayTarget("R3", "RealPlayer") && !m.mayTarget("R0", "R3"), "nobody attacks the bot king / leader / members");
        m.startWar("Red", "Blue");
        ok(m.enemies("B1", "R0") && m.enemies("R0", "B1") && m.enemies("B2", "RealPlayer"), "bot king is an enemy for the other team and vice versa");
        ok(!m.enemies("R1", "R0"), "king and leader are friends");
        m.setLeader("Red", "R1");
        m.setKing("Red", "R1");
        ok(m.get("Red").leader.equals("r1") && m.get("Red").king.equals("r1"), "leader can also become king (keeps both roles)");
        TeamModel l = TeamModel.load(m.save());
        ok("r1".equals(l.get("Red").leader) && "r1".equals(l.get("Red").king) && l.enemies("B1", "R2"), "roles + war survive save/load");
        TeamModel old = TeamModel.load(List.of("team;Old;boss;kitx;a,b"));   // Stage 10 file without the leader field
        ok(old.get("Old").king.equals("boss") && old.get("Old").leader == null && old.get("Old").bots.size() == 2, "old team file still loads");
        m.removeBot("R1");
        ok(m.get("Red").king == null && m.get("Red").leader == null, "removing the bot clears its roles");
    }

    static void duels() {
        DuelModel d = new DuelModel();
        ok(!d.start("A", "a"), "self duel refused (case-insensitive)");
        ok(d.start("BotA", "BotB") && d.dueling("bota", "BOTB") && d.dueling("BotB", "BotA"), "bot vs bot duel both ways");
        ok(d.opponentOf("BotA").equals("botb"), "opponent");
        ok(d.start("BotC", "Dev") && d.dueling("BotC", "dev") && !d.dueling("BotC", "BotA"), "separate duel");
        ok(d.startOneSided("BotE", "Dev") && d.dueling("BotE", "Dev"), "one-sided duel: bot attacks player");
        ok(!d.dueling("Dev", "BotZ"), "unrelated pairs are not duels");
        List<String> ended = d.end("BotA");
        ok(ended.contains("bota") && ended.contains("botb") && !d.has("BotB"), "ending one end ends the pair");
        d.start("X", "Y"); d.start("X", "Z");
        ok(!d.has("Y") && d.dueling("X", "Z"), "a new duel replaces the old one");
        d.clear(); ok(d.size() == 0, "clear");
    }

    static void chooser() {
        UUID du = id(1), r = id(2), mn = id(3), tr = id(4), w = id(5), p = id(6);
        ok(TargetChooser.choose(null, null, du, r, mn, tr, w, p).source() == TargetChooser.Source.DUEL, "duel beats everything");
        ok(TargetChooser.choose(null, null, null, r, mn, tr, w, p).source() == TargetChooser.Source.RETALIATION, "retaliation next");
        ok(TargetChooser.choose(null, null, null, null, mn, tr, w, p).source() == TargetChooser.Source.MANUAL, "manual before track");
        ok(TargetChooser.choose(null, null, null, null, null, tr, w, p).source() == TargetChooser.Source.TRACK, "track before war");
        ok(TargetChooser.choose(null, null, null, null, null, null, w, p).source() == TargetChooser.Source.WAR, "war before people");
        ok(TargetChooser.choose(id(9), TargetChooser.Source.DUEL, null, r, null, null, null, null).target().equals(id(9)), "a duel is never replaced by retaliation");
        ok(TargetChooser.choose(id(9), TargetChooser.Source.TRACK, null, null, null, null, w, p).target().equals(id(9)), "tracking is not replaced by war / people targets");
        ok(TargetChooser.choose(null, null, r, mn, w, p).source() == TargetChooser.Source.RETALIATION, "old 6-arg overload still works");
    }

    // ---- route
    static PathTrail walk(double[][] way, double step, PathTrail t, List<double[]> sampled) {
        double[] cur = way[0].clone();
        t.add(cur[0], cur[1], cur[2]);
        for (int i = 1; i < way.length; i++) {
            double dx = way[i][0] - cur[0], dy = way[i][1] - cur[1], dz = way[i][2] - cur[2];
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            int n = (int) Math.ceil(len / step);
            for (int k = 1; k <= n; k++) {
                double f = (double) k / n;
                cur = new double[]{way[i - 1][0] + (way[i][0] - way[i - 1][0]) * f, way[i - 1][1] + dy * 0 + (way[i][1] - way[i - 1][1]) * f, way[i - 1][2] + (way[i][2] - way[i - 1][2]) * f};
                t.add(cur[0], cur[1], cur[2]);
                if (sampled != null) sampled.add(cur.clone());
            }
            cur = way[i].clone();
        }
        return t;
    }

    static void trail() {
        PathTrail t = new PathTrail(100);
        ok(t.pointAt(5) == null && t.size() == 0, "empty trail");
        t.add(0, 0, 0);
        ok(!t.add(0.4, 0, 0), "tiny moves are not stored");
        ok(t.add(3, 0, 0) && t.add(3, 0, 4) && Math.abs(t.headS() - 7) < 1e-9, "arc length adds up (3 + 4)");
        double[] p = t.pointAt(3 + 2);
        ok(Math.abs(p[0] - 3) < 1e-9 && Math.abs(p[2] - 2) < 1e-9, "interpolation round the corner");
        ok(t.pointAt(-5)[0] == 0 && t.pointAt(999)[2] == 4, "clamped at both ends");
        PathTrail.Near n = t.nearest(2.9, 0, 0.5, 0, 100);
        ok(n != null && Math.abs(n.s() - 3) < 1e-9, "nearest point");
        ok(t.nearest(0, 0, 0, 50, 60) == null, "empty window -> null");
        t.add(3, 0, 4 + 40);                          // jump of 40 blocks = teleport
        ok(t.size() == 1 && t.headS() == 0, "teleport starts a new route");
        t.add(3, 5, 44);                               // vertical step (stairs / ladder) counts
        ok(Math.abs(t.headS() - 5) < 1e-9, "vertical movement counts as route");
    }

    static void groups() {
        FollowGroups g = new FollowGroups();
        g.join(id(100), id(1)); g.join(id(100), id(2)); g.join(id(100), id(3)); g.join(id(200), id(4));
        ok(g.indexOf(id(1)) == 0 && g.indexOf(id(2)) == 1 && g.indexOf(id(3)) == 2 && g.indexOf(id(4)) == 0, "slots in join order");
        g.leave(id(2));
        ok(g.indexOf(id(3)) == 1 && g.indexOf(id(2)) == -1, "the group closes the gap");
        g.join(id(200), id(1));
        ok(g.indexOf(id(1)) == 1 && g.followers(id(100)) == 1 && g.followers(id(200)) == 2, "joining another player moves the bot");
        g.retainBots(Set.of(id(4)));
        ok(g.followers(id(100)) == 0 && g.followers(id(200)) == 1 && g.followedPlayers().size() == 1, "cleanup of vanished bots");
    }

    static double distToPolyline(double[] p, double[][] way) {
        double best = 1e18;
        for (int i = 1; i < way.length; i++) {
            double ax = way[i - 1][0], az = way[i - 1][2], bx = way[i][0], bz = way[i][2];
            double vx = bx - ax, vz = bz - az, wx = p[0] - ax, wz = p[2] - az;
            double f = Math.max(0, Math.min(1, (wx * vx + wz * vz) / Math.max(1e-9, vx * vx + vz * vz)));
            double dx = p[0] - (ax + vx * f), dz = p[2] - (az + vz * f);
            best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
        }
        return best;
    }

    // a route with S-turns, a U-turn, a narrow zig-zag and a staircase
    static final double[][] ROUTE = {
        {0, 64, 0}, {40, 64, 0}, {40, 64, 30}, {10, 64, 30}, {10, 64, 60}, {50, 64, 60},
        {50, 64, 66}, {44, 64, 66}, {44, 64, 72}, {50, 64, 72}, {50, 70, 90}, {20, 70, 90}};

    static void routeSim() {
        PathTrail t = new PathTrail(400);
        int bots = 5; double spacing = 5.5;
        double[][] pos = new double[bots][];
        double[] prog = new double[bots];
        for (int i = 0; i < bots; i++) { pos[i] = new double[]{0, 64, 0}; prog[i] = Double.NaN; }
        // the player walks the route at 0.215 blocks/tick; bots walk at 0.22 straight to their target point
        double maxDev = 0; int overtakes = 0, holds = 0; int totalTicks = 0;
        double[] player = ROUTE[0].clone();
        List<double[]> pts = new ArrayList<>();
        walk(ROUTE, 0.215, new PathTrail(400), pts);          // sampled player positions
        for (double[] pp : pts) {
            t.add(pp[0], pp[1], pp[2]);
            for (int i = 0; i < bots; i++) {
                var o = RouteFollow.decide(t, pos[i][0], pos[i][1], pos[i][2], spacing * (i + 1), prog[i], 1.0);
                if (!Double.isNaN(o.progress())) prog[i] = o.progress();
                if (o.mode() == RouteFollow.Mode.ROUTE || o.mode() == RouteFollow.Mode.LOST) {
                    double dx = o.x() - pos[i][0], dy = o.y() - pos[i][1], dz = o.z() - pos[i][2];
                    double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    double v = Math.min(len, 0.23);
                    if (len > 1e-6) { pos[i][0] += dx / len * v; pos[i][1] += dy / len * v; pos[i][2] += dz / len * v; }
                } else if (o.mode() == RouteFollow.Mode.HOLD) holds++;
                maxDev = Math.max(maxDev, distToPolyline(pos[i], ROUTE));
            }
            totalTicks++;
        }
        ok(totalTicks > 1000, "the route is long (" + totalTicks + " ticks)");
        ok(maxDev <= 2.6, "bots stay within 2.6 blocks of the player's recorded route - no corner cutting (max " + String.format("%.2f", maxDev) + ")");
        // after the player stopped: spacing along the route
        for (int k = 0; k < 400; k++) {
            for (int i = 0; i < bots; i++) {
                var o = RouteFollow.decide(t, pos[i][0], pos[i][1], pos[i][2], spacing * (i + 1), prog[i], 1.0);
                if (!Double.isNaN(o.progress())) prog[i] = o.progress();
                if (o.mode() == RouteFollow.Mode.ROUTE || o.mode() == RouteFollow.Mode.LOST) {
                    double dx = o.x() - pos[i][0], dy = o.y() - pos[i][1], dz = o.z() - pos[i][2];
                    double len = Math.sqrt(dx * dx + dy * dy + dz * dz), v = Math.min(len, 0.23);
                    if (len > 1e-6) { pos[i][0] += dx / len * v; pos[i][1] += dy / len * v; pos[i][2] += dz / len * v; }
                }
            }
        }
        boolean ordered = true, spaced = true;
        double[] arc = new double[bots];
        for (int i = 0; i < bots; i++) arc[i] = t.nearest(pos[i][0], pos[i][1], pos[i][2], t.firstS(), t.headS()).s();
        for (int i = 0; i < bots; i++) {
            double want = t.headS() - spacing * (i + 1);
            if (Math.abs(arc[i] - want) > 2.0) spaced = false;
            if (i > 0 && arc[i] >= arc[i - 1]) ordered = false;
        }
        ok(ordered, "bots stay in route order (nobody overtook): " + Arrays.toString(arc));
        ok(spaced, "each bot sits ~5.5 blocks of ROUTE behind the one before it");
        boolean apart = true;
        for (int i = 0; i < bots; i++) for (int j = i + 1; j < bots; j++)
            if (Math.hypot(pos[i][0] - pos[j][0], pos[i][2] - pos[j][2]) < 2.5) apart = false;
        ok(apart, "no two bots stand closer than 2.5 blocks");
        ok(holds > 0, "bots hold their slot instead of crowding");
    }

    static void routeSimStopsAndCorners() {
        // player stops: followers stop in their slots, do not keep walking to the player
        PathTrail t = new PathTrail(200);
        double[][] way = {{0, 64, 0}, {30, 64, 0}, {30, 64, 20}};
        walk(way, 0.2, t, null);
        double[] pos = {0, 64, 0}; double prog = Double.NaN;
        for (int k = 0; k < 2000; k++) {
            var o = RouteFollow.decide(t, pos[0], pos[1], pos[2], 11.0, prog, 1.0);
            if (!Double.isNaN(o.progress())) prog = o.progress();
            if (o.mode() == RouteFollow.Mode.ROUTE || o.mode() == RouteFollow.Mode.LOST) {
                double dx = o.x() - pos[0], dz = o.z() - pos[2], len = Math.hypot(dx, dz), v = Math.min(len, 0.23);
                if (len > 1e-6) { pos[0] += dx / len * v; pos[2] += dz / len * v; }
            }
        }
        double dHead = Math.hypot(pos[0] - 30, pos[2] - 20);
        ok(dHead > 7 && dHead < 14, "a standing follower keeps its distance to the player, " + String.format("%.1f", dHead));
        var o1 = RouteFollow.decide(t, pos[0], pos[1], pos[2], 11.0, prog, 1.0);
        ok(o1.mode() == RouteFollow.Mode.HOLD, "and holds");
        var early = RouteFollow.decide(t, 0, 64, 0, 500.0, Double.NaN, 1.0);
        ok(early.mode() == RouteFollow.Mode.CATCHUP, "route shorter than the slot -> CATCHUP (the caller follows normally)");
        var empty = RouteFollow.decide(new PathTrail(50), 0, 0, 0, 5, Double.NaN, 1.0);
        ok(empty.mode() == RouteFollow.Mode.CATCHUP, "no route yet -> CATCHUP");
    }

    static void lostAndTeleport() {
        PathTrail t = new PathTrail(200);
        walk(new double[][]{{0, 64, 0}, {40, 64, 0}}, 0.2, t, null);
        var far = RouteFollow.decide(t, 20, 64, 40, 5.5, Double.NaN, 1.0);      // bot 40 blocks beside the route
        ok(far.mode() == RouteFollow.Mode.LOST && Math.abs(far.z()) < 1e-6 && far.sprint(), "a bot far off the route is told to rejoin at the closest point (sprinting)");
        var near = RouteFollow.decide(t, 20, 64, 5, 5.5, Double.NaN, 1.0);
        ok(near.mode() == RouteFollow.Mode.LOST && !near.sprint(), "a bot 5 blocks off rejoins calmly");
        t.add(500, 64, 500);                                                    // player teleports
        ok(t.size() == 1, "teleport resets the route");
        var after = RouteFollow.decide(t, 20, 64, 5, 5.5, Double.NaN, 1.0);
        ok(after.mode() == RouteFollow.Mode.CATCHUP, "after a teleport the bots simply follow the player until a route exists again");
    }

    static void memory() {
        PathTrail t = new PathTrail(300);
        long start = System.nanoTime();
        double x = 0;
        for (int i = 0; i < 2_000_000; i++) { x += 1.2; t.add(x, 64, (i % 100) * 0.0); if (x > 15) x = 0; t.add(x, 64, 0); }
        ok(t.size() <= 320, "route memory is bounded (" + t.size() + " points after 4 million updates)");
        double ms = (System.nanoTime() - start) / 1e6;
        ok(ms < 4000, "4M trail updates fast (" + (int) ms + " ms)");
        PathTrail big = new PathTrail(300);
        for (int i = 0; i < 400; i++) big.add(i * 1.0, 64, 0);
        long t0 = System.nanoTime();
        for (int i = 0; i < 100000; i++) RouteFollow.decide(big, 300, 64, 0.5, 55, 245, 1.0);
        ok((System.nanoTime() - t0) / 1e6 < 3000, "100k route decisions fast");
    }
}
