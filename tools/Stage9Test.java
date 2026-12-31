import com.pixy.bot.*;
import java.util.*;
import java.util.stream.*;

/** Plain-Java checks of the Stage 9 rules (names, tactical spreading, pickup scoring, trolling, AI state). No Minecraft. */
public class Stage9Test {
    static int checks = 0;
    static void ok(boolean c, String what) { checks++; if (!c) throw new AssertionError("FAILED: " + what); System.out.println("ok  " + what); }

    static final String[] PROMPT_NAMES = ("NotYourRohan ItsRudra MrKabir DarkYash KillerArjun OPShiv ProKrish ToxicVeer RoyalRishi SilentRaj "
        + "SavageSid UnknownRudra FoxyRohan CrazyFox ShadowWolf DemonAarav MrFox DarkPanther NinjaKabir GhostRishi "
        + "AngryTiger WolfX BlackFox PsychoCat LuckyFox FrostWolf PhantomYash AlphaWolf GamingWithRohan ItsAaravYT "
        + "RohanPlays YashGaming RudraYT HeyItsArjun ProWithRishi OfficialVeer ItsKrishOP AriseYT JustRudra ItsYourYash "
        + "Zynox Xyro Damox Foxify Nexar Vexon Zyrex Draxon Xypher Foxzen").split(" ");

    public static void main(String[] a) {
        names();
        tactical();
        pickup();
        troll();
        state();
        System.out.println("ALL STAGE 9 LOGIC TESTS PASSED (" + checks + " checks)");
    }

    // ------------------------------------------------------------------ usernames
    static void names() {
        List<IdentityEntry> old = DefaultIdentities.list();
        List<IdentityEntry> add = Stage9Identities.list();
        ok(add.size() == 50 && PROMPT_NAMES.length == 50, "exactly 50 Stage 9 names");
        boolean same = true; for (int i = 0; i < 50; i++) same &= add.get(i).name.equals(PROMPT_NAMES[i]);
        ok(same, "the 50 names are exactly the list from the prompt, in order");
        ok(add.stream().allMatch(e -> e.name.matches("[A-Za-z0-9_]{3,16}")), "all 50 are valid Minecraft names (3-16 chars)");
        Set<String> oldNames = old.stream().map(e -> e.name.toLowerCase()).collect(Collectors.toSet());
        ok(add.stream().noneMatch(e -> oldNames.contains(e.name.toLowerCase())) && add.stream().map(e -> e.name.toLowerCase()).distinct().count() == 50,
           "none of them clashes with a Stage 8 name or with each other");
        Set<String> oldSkins = old.stream().map(e -> e.skin).collect(Collectors.toSet());
        ok(add.stream().allMatch(e -> oldSkins.contains(e.skin)) && add.stream().map(e -> e.skin).distinct().count() == 50, "each new name gets a different, known-good skin account");

        List<IdentityEntry> merged = IdentityMerge.merge(old, add);
        boolean intact = merged.size() == 100;
        for (int i = 0; i < 50; i++) intact &= merged.get(i).name.equals(old.get(i).name) && merged.get(i).skin.equals(old.get(i).skin);
        ok(intact, "merge: 100 identities, the original 50 unchanged and in the same positions");
        ok(IdentityMerge.merge(merged, add).size() == 100, "merging again adds nothing");
        List<IdentityEntry> custom = new ArrayList<>(old.subList(0, 10)); custom.get(0).name = "MyOwnName"; custom.add(new IdentityEntry("zynox", "Dream"));
        List<IdentityEntry> m2 = IdentityMerge.merge(custom, add);
        ok(m2.size() == 10 + 1 + 49 && m2.get(0).name.equals("MyOwnName") && m2.stream().filter(e -> e.name.equalsIgnoreCase("Zynox")).count() == 1,
           "a customised file keeps its own entries (even a user's 'zynox'), only missing names are appended");

        // 100 + 400 spawns: never two active bots with one name, removed bots free their name
        Random rnd = new Random(1);
        Set<String> active = new HashSet<>(); int fallback = 1; boolean unique = true; int forged = 0;
        for (int i = 0; i < 500; i++) {
            IdentityEntry e = UniqueNames.choose(merged, n -> !active.contains(n.toLowerCase()), rnd, () -> 0 + 1);
            unique &= active.add(e.name.toLowerCase());
            if (i >= 100) forged++;
        }
        ok(unique && active.size() == 500, "500 simultaneously active bots: 500 different names (100 identities, then forged names)");
        active.clear();
        Set<String> first = new HashSet<>();
        for (int i = 0; i < 100; i++) { IdentityEntry e = UniqueNames.choose(merged, n -> !active.contains(n.toLowerCase()), rnd, () -> 1); active.add(e.name.toLowerCase()); first.add(e.name); }
        ok(first.size() == 100 && merged.stream().allMatch(e -> first.contains(e.name)), "the first 100 bots use all 100 identities exactly once (so the first 50 are 50 different names)");
        String freed = merged.get(77).name; active.remove(freed.toLowerCase());
        ok(UniqueNames.choose(merged, n -> !active.contains(n.toLowerCase()), rnd, () -> 1).name.equals(freed), "a removed bot's name is released and handed out again");
        Set<String> reserved = new HashSet<>(); for (IdentityEntry e : merged) reserved.add(e.name.toLowerCase());
        IdentityEntry ex = UniqueNames.choose(merged, n -> !reserved.contains(n.toLowerCase()), rnd, () -> 1);
        ok(!reserved.contains(ex.name.toLowerCase()) && ex.name.matches("[A-Za-z0-9_]{3,16}"), "pool exhausted: a new valid unique name is created instead of a duplicate (" + ex.name + ")");
        int[] ctr = { 0 }; Set<String> everything = new HashSet<>();
        IdentityEntry fb = UniqueNames.choose(List.of(new IdentityEntry("AAA", "x")), n -> n.startsWith("Bot") && !everything.contains(n), rnd, () -> ++ctr[0]);
        ok(fb.name.equals("Bot1"), "even a one-name pool never fails (falls back to Bot<n>)");
    }

    // ------------------------------------------------------------------ tactical spreading
    static List<TacticalPlanner.BotState> swarm(int n, double radius, long seed) {
        Random r = new Random(seed); List<TacticalPlanner.BotState> l = new ArrayList<>();
        for (int i = 0; i < n; i++) { double ang = r.nextDouble() * 6.283, d = 3 + r.nextDouble() * radius; l.add(new TacticalPlanner.BotState(new UUID(0, i), Math.cos(ang) * d, Math.sin(ang) * d, 20f)); }
        return l;
    }
    static double minPair(Collection<TacticalPlanner.Assignment> as) {
        List<TacticalPlanner.Assignment> l = new ArrayList<>(as); double m = 1e9;
        for (int i = 0; i < l.size(); i++) for (int j = i + 1; j < l.size(); j++) m = Math.min(m, Math.hypot(l.get(i).x() - l.get(j).x(), l.get(i).z() - l.get(j).z()));
        return m;
    }
    static void tactical() {
        TacticalPlanner.Params P = new TacticalPlanner.Params();
        for (int n : new int[] { 2, 6, 10, 50, 100, 300 }) {
            TacticalPlanner pl = new TacticalPlanner(P);
            var bots = swarm(n, 30, n);
            var out = pl.plan(0, 0, 0, bots);
            long eng = out.values().stream().filter(x -> x.role() == TacticalPlanner.Role.ENGAGE).count();
            long flank = out.values().stream().filter(x -> x.role() == TacticalPlanner.Role.FLANK).count();
            ok(out.size() == n && eng == Math.min(P.maxEngagers, n) && (n < 10 || flank > 0),
               n + " bots: every bot has a place; " + eng + " engage, " + flank + " flank, " + (n - eng - flank) + " wait");
        }
        { var out = new TacticalPlanner(P).plan(0, 0, 0, swarm(100, 30, 5));
          Map<TacticalPlanner.Role, List<TacticalPlanner.Assignment>> by = out.values().stream().collect(Collectors.groupingBy(TacticalPlanner.Assignment::role));
          double worst = 1e9; Map<Long, List<TacticalPlanner.Assignment>> rings = new HashMap<>();
          for (var as : out.values()) rings.computeIfAbsent(Math.round(Math.hypot(as.x(), as.z()) * 10), k -> new ArrayList<>()).add(as);
          for (var r : rings.values()) if (r.size() > 1) worst = Math.min(worst, minPair(r));
          ok(worst >= P.minSpacing - 1e-6, "100 bots around one player: nobody on a ring is closer than " + P.minSpacing + " blocks (closest " + String.format("%.2f", worst) + ")");
          Set<String> slots = out.values().stream().map(x -> Math.round(x.x() * 100) + "," + Math.round(x.z() * 100)).collect(Collectors.toSet());
          ok(slots.size() == 100, "100 bots get 100 different positions (no shared spot, no identical paths)");
          ok(by.get(TacticalPlanner.Role.WAIT).size() > 50, "most of a big crowd waits on wider rings instead of rushing in"); }
        // roles are dynamic
        { TacticalPlanner pl = new TacticalPlanner(P); var bots = swarm(20, 15, 9);
          var t0 = pl.plan(0, 0, 0, bots);
          Set<UUID> e0 = t0.entrySet().stream().filter(e -> e.getValue().role() == TacticalPlanner.Role.ENGAGE).map(Map.Entry::getKey).collect(Collectors.toSet());
          var t1 = pl.plan(40, 0, 0, bots);
          Set<UUID> e1 = t1.entrySet().stream().filter(e -> e.getValue().role() == TacticalPlanner.Role.ENGAGE).map(Map.Entry::getKey).collect(Collectors.toSet());
          ok(e0.equals(e1), "engagers stay the same between plans (no flickering roles)");
          var t2 = pl.plan(P.rotateTicks + 10, 0, 0, bots);
          Set<UUID> e2 = t2.entrySet().stream().filter(e -> e.getValue().role() == TacticalPlanner.Role.ENGAGE).map(Map.Entry::getKey).collect(Collectors.toSet());
          ok(e2.size() == 6 && Collections.disjoint(e0, e2), "after " + P.rotateTicks / 20 + " s the engagers step back and six waiting bots take over (rotation)");
          var few = swarm(4, 10, 3); TacticalPlanner p2 = new TacticalPlanner(P); p2.plan(0, 0, 0, few);
          var late = p2.plan(10000, 0, 0, few);
          ok(late.values().stream().allMatch(x -> x.role() == TacticalPlanner.Role.ENGAGE), "with no spare bots nobody is rotated out (everyone keeps fighting)"); }
        { var bots = swarm(12, 15, 4); bots.set(3, new TacticalPlanner.BotState(bots.get(3).id(), bots.get(3).x(), bots.get(3).z(), 4f));
          var out = new TacticalPlanner(P).plan(0, 0, 0, bots);
          ok(out.get(bots.get(3).id()).role() == TacticalPlanner.Role.SUPPORT && Math.hypot(out.get(bots.get(3).id()).x(), out.get(bots.get(3).id()).z()) >= P.supportRadius - 1e-6,
             "a badly hurt bot becomes SUPPORT and keeps " + P.supportRadius + "+ blocks away"); }
        { var bots = swarm(6, 10, 2); var out = new TacticalPlanner(P).plan(0, 0, 0, bots);
          double[] ang = out.values().stream().filter(x -> x.role() == TacticalPlanner.Role.ENGAGE).mapToDouble(x -> Math.atan2(x.z(), x.x())).sorted().toArray();
          double minGap = 9; for (int i = 0; i < ang.length; i++) minGap = Math.min(minGap, (ang[(i + 1) % ang.length] - ang[i] + 6.2832) % 6.2832);
          ok(Math.abs(minGap - Math.PI / 3) < 1e-6, "6 engagers approach from 6 evenly spread directions (60 degrees apart)"); }
        { var out = new TacticalPlanner(P).plan(0, 0, 0, List.of(new TacticalPlanner.BotState(new UUID(0, 1), 5, 5, 20f)));
          ok(out.size() == 1 && out.values().iterator().next().role() == TacticalPlanner.Role.ENGAGE, "one bot alone simply engages");
          ok(new TacticalPlanner(P).plan(0, 0, 0, List.of()).isEmpty(), "no bots: nothing"); }
        { TacticalPlanner pl = new TacticalPlanner(P); var bots = swarm(100, 30, 8); long t0 = System.nanoTime();
          for (int i = 0; i < 2000; i++) pl.plan(i * 10L, 0, 0, bots);
          double ms = (System.nanoTime() - t0) / 1e6 / 2000;
          ok(ms < 2.0, "planning 100 bots takes " + String.format("%.3f", ms) + " ms per plan (done once per 0.5 s for ALL bots)"); }
        { TacticalPlanner pl = new TacticalPlanner(P); var bots = swarm(30, 20, 11); pl.plan(0, 0, 0, bots);
          pl.plan(10, 0, 0, bots.subList(0, 3));
          ok(pl.engagedCount() <= 3, "bots that left the fight are forgotten (no memory growth)"); }
    }

    // ------------------------------------------------------------------ pickup
    static void pickup() {
        ok(PickupPolicy.score(PickupPolicy.TOTEM, 6) > PickupPolicy.score(PickupPolicy.BLOCKS, 1), "a totem 6 blocks away beats a stack of blocks right next to the bot");
        ok(PickupPolicy.score(PickupPolicy.GOLDEN_APPLE, 1) > PickupPolicy.score(PickupPolicy.GOLDEN_APPLE, 5), "same item: the nearer one first");
        ok(PickupPolicy.score(0, 1) == 0, "an unwanted item (value 0) scores nothing");
        ok(PickupPolicy.upgradeValue(PickupPolicy.WEAPON_BASE, 8, 3) == 80 && PickupPolicy.upgradeValue(PickupPolicy.WEAPON_BASE, 3.1, 3) < 61, "a much better weapon is worth more than a marginal upgrade");
        ok(PickupPolicy.worthDetour(false, false, 10, 40), "not fighting: even cheap useful items are collected");
        ok(!PickupPolicy.worthDetour(true, false, 10, 40) && PickupPolicy.worthDetour(true, false, 70, 40), "fighting but safe: only valuable items are worth a detour");
        ok(!PickupPolicy.worthDetour(true, true, 90, 40), "enemy on top of the bot: no item is worth leaving the fight");
        ok(!PickupPolicy.worthDetour(false, false, 0, 40), "item the bot cannot use: never");
    }

    // ------------------------------------------------------------------ trolling
    static void troll() {
        // a stationary player; the bot walks 0.215 b/tick forward, 0.17 backward
        for (long seed = 1; seed <= 30; seed++) {
            TrollScript s = new TrollScript(seed);
            double dist = 12; int lastHit = -1000, minGap = 1000, hits = 0, maxHitsInRow = 0, rowHits = 0; boolean backWithHit = false, hitFar = false;
            int cooldown = 0; TrollScript.Phase prev = s.phase(); int phaseChanges = 0;
            for (int t = 0; t < 3000; t++) {
                cooldown = Math.max(0, cooldown - 1);
                s.tick(dist, cooldown == 0, true, false);
                if (s.hit) { if (dist > 3.2) hitFar = true; hits++; cooldown = 12; if (t - lastHit < minGap) minGap = t - lastHit; lastHit = t; backWithHit |= s.back || s.moveToward; }
                if (s.moveToward) dist -= s.sprint ? 0.28 : 0.215;
                if (s.back) dist += 0.17;
                dist = Math.max(0.8, dist);
                if (s.phase() != prev) { phaseChanges++; prev = s.phase(); }
            }
            if (seed == 1) {
                ok(s.rounds() >= 5, "trolling repeats: " + s.rounds() + " rounds of approach / hit / back off / pause in 2.5 minutes");
            }
            ok(!backWithHit && !hitFar, "seed " + seed + ": hits only happen in striking range, never while moving");
            double perMin = hits / 2.5; ok(perMin <= 16, "seed " + seed + ": " + String.format("%.0f", perMin) + " hits/min (playful, not continuous combat)");
        }
        // 1 or 2 hits per round
        { TrollScript s = new TrollScript(5); double dist = 10; int cd = 0; List<Integer> perRound = new ArrayList<>(); int last = 0;
          for (int t = 0; t < 6000; t++) { cd = Math.max(0, cd - 1); s.tick(dist, cd == 0, true, false); if (s.hit) cd = 12; if (s.moveToward) dist -= 0.215; if (s.back) dist += 0.17; dist = Math.max(0.8, dist);
            if (s.rounds() != last) { perRound.add(s.hitsDone()); last = s.rounds(); } }
          List<Integer> d = new ArrayList<>(); for (int i = 1; i < perRound.size(); i++) d.add(perRound.get(i) - perRound.get(i - 1));
          ok(!d.isEmpty() && d.stream().allMatch(x -> x >= 1 && x <= 2) && d.contains(1) && d.contains(2), "every round has one or two hits (" + d.stream().distinct().sorted().collect(Collectors.toList()) + " seen)"); }
        { TrollScript s = new TrollScript(3); double dist = 10; int hits = 0;
          for (int t = 0; t < 2000; t++) { s.tick(dist, true, false, false); if (s.hit) hits++; if (s.moveToward) dist -= 0.215; if (s.back) dist += 0.17; dist = Math.max(0.8, dist); }
          ok(hits == 0 && s.rounds() > 3, "player too hurt (canHurt = false): the bot only scares, it never hits"); }
        { TrollScript s = new TrollScript(4); double dist = 2.0; boolean ended = false;
          for (int t = 0; t < 400; t++) { s.tick(dist, false, true, true); if (s.phase() == TrollScript.Phase.PAUSE) { ended = true; break; } if (s.back) dist += 0.1; }
          ok(ended, "no safe ground behind: back-off ends at once instead of walking off an edge"); }
        { TrollScript s = new TrollScript(6); double dist = 2.0; s.tick(dist, true, true, false); for (int i = 0; i < 5; i++) s.tick(2.0, false, true, false);
          s.tick(20.0, true, true, false); ok(s.phase() == TrollScript.Phase.APPROACH, "player runs away mid-strike: the bot goes after them again"); }
        { Set<String> pauses = new HashSet<>();
          for (long seed = 1; seed <= 40; seed++) { TrollScript s = new TrollScript(seed); double dist = 10; boolean strafed = false, hopped = false;
            for (int t = 0; t < 1500; t++) { s.tick(dist, true, true, false); strafed |= s.strafe != 0; hopped |= s.hop; if (s.moveToward) dist -= 0.215; if (s.back) dist += 0.17; dist = Math.max(0.8, dist); }
            pauses.add(strafed + "/" + hopped); }
          ok(pauses.contains("true/true") || pauses.size() >= 2, "pauses vary: strafing sideways, hopping or just standing"); }
    }

    // ------------------------------------------------------------------ one owner per tick
    static void state() {
        int combos = 0; boolean one = true;
        for (int m = 0; m < 256; m++) {
            AiState s = AiState.resolve((m & 1) != 0, (m & 2) != 0, (m & 4) != 0, (m & 8) != 0, (m & 16) != 0, (m & 32) != 0, (m & 64) != 0, (m & 128) != 0);
            one &= s != null; combos++;
        }
        ok(one && combos == 256, "all 256 combinations of active systems resolve to exactly one owner");
        ok(AiState.resolve(true, true, false, false, false, true, true, true) == AiState.COMBAT, "hunting beats orders, trolling and acting");
        ok(AiState.resolve(false, false, false, false, true, true, true, true) == AiState.ORDER, "an order beats trolling, acting and pickup");
        ok(AiState.resolve(false, false, false, false, true, false, true, true) == AiState.TROLLING, "trolling beats acting and pickup");
        ok(AiState.resolve(false, false, false, false, true, false, false, true) == AiState.ACTING, "acting beats pickup");
        ok(AiState.resolve(false, false, false, false, true, false, false, false) == AiState.ITEM_PICKUP && AiState.resolve(false, false, false, false, false, false, false, false) == AiState.IDLE, "pickup, then idle");
        ok(AiState.resolve(true, true, true, true, true, false, false, false) == AiState.RETREATING, "a retreating (healing) bot is not interrupted by anything");
        ok(AiState.resolve(true, true, false, true, false, false, false, false) == AiState.TACTICAL_POSITIONING && AiState.resolve(true, true, false, false, true, false, false, false) == AiState.ITEM_PICKUP,
           "hunting: tactical positioning or a pickup detour, otherwise plain combat");
    }
}
