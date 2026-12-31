import com.pixy.bot.*;
import java.util.*;

/** Stage 10 pure-logic tests (teams, war, targeting rules, kits, inventory layout). No Minecraft involved. */
public class Stage10Test {
    static int checks = 0, fails = 0;
    static void ok(boolean c, String m) { checks++; if (!c) { fails++; System.out.println("FAIL: " + m); } }
    static UUID id(int n) { return new UUID(0, n); }

    public static void main(String[] a) {
        teams(); war(); persistence(); distributor(); chooser(); kits(); inventory(); scale();
        System.out.println(fails == 0 ? "ALL STAGE 10 LOGIC TESTS PASSED (" + checks + " checks)" : fails + " FAILED of " + checks);
        if (fails > 0) System.exit(1);
    }

    static TeamModel twoTeams() {
        TeamModel m = new TeamModel();
        m.create("Red"); m.create("Blue");
        for (int i = 0; i < 10; i++) { m.addBot("Red", "R" + i); m.addBot("Blue", "B" + i); }
        m.setKing("Red", "KingRed"); m.setKing("Blue", "KingBlue");
        return m;
    }

    static void teams() {
        TeamModel m = twoTeams();
        ok(!m.create("red"), "duplicate team name (case-insensitive) refused");
        ok(!m.create("bad name!"), "invalid team name refused");
        ok(m.get("RED").bots.size() == 10 && m.get("blue").bots.size() == 10, "10 bots each");
        ok(m.teamOf("kingred").name.equals("Red"), "king is a team member (case-insensitive)");
        ok(m.teamOf("nobody") == null, "unknown has no team");
        ok(m.sameTeam("R1", "KingRed") && !m.sameTeam("R1", "B1"), "same team detection incl. king");
        m.addBot("Blue", "R1");
        ok(m.teamOf("R1").name.equals("Blue") && !m.get("Red").bots.contains("r1"), "a member moves, never in two teams");
        m.setKing("Red", "Other");
        ok(m.get("Red").king.equals("other") && m.teamOf("kingred") == null, "new king replaces the old one");
        ok(!m.setKing("Nope", "x") && !m.addBot("Nope", "x"), "unknown team refused");
        m.removeBot("R2");
        ok(m.teamOf("R2") == null, "removed bot has no team");
        ok(m.delete("Blue") && m.teamOf("B1") == null, "deleting a team frees its members");
    }

    static void war() {
        TeamModel m = twoTeams();
        ok(m.state() == TeamModel.WarState.PEACE, "starts at peace");
        ok(!m.enemies("R1", "B1"), "no enemies at peace");
        ok(m.startWar("Red", "Blue"), "war starts");
        ok(m.state() == TeamModel.WarState.WAR_ACTIVE, "war active");
        ok(m.enemies("R1", "B1") && m.enemies("B1", "R1"), "enemies both ways");
        ok(m.enemies("R3", "KingBlue") && m.enemies("KingRed", "B4"), "bots vs king recognised as enemies");
        ok(!m.enemies("R1", "R2") && !m.enemies("B1", "B2"), "Red never enemy of Red, Blue never of Blue");
        ok(!m.enemies("R1", "KingRed") && !m.enemies("B1", "KingBlue"), "own king is never an enemy");
        ok(!m.mayTarget("R1", "R5") && !m.mayTarget("R1", "KingRed") && m.mayTarget("R1", "B1"), "loyalty: may not target teammates");
        ok(!m.enemies("R1", "stranger"), "teamless players are not war enemies");
        ok(m.atWarAny("R1") && !m.atWarAny("stranger"), "atWarAny");
        ok(!m.startWar("Red", "Red") && !m.startWar("Red", "Green"), "bad war refused");
        ok(m.stopWar() == 1 && m.state() == TeamModel.WarState.WAR_ENDED, "war ends -> WAR_ENDED");
        ok(!m.enemies("R1", "B1"), "after the war nobody is an enemy any more");
        ok(m.mayTarget("R1", "B1") && !m.mayTarget("R1", "R2"), "loyalty still holds after the war");
        m.create("Green"); m.addBot("Green", "G1");
        ok(m.startWarAll() == 3 && m.enemies("G1", "R1") && m.enemies("G1", "B1"), "startWarAll covers every pair");
    }

    static void persistence() {
        TeamModel m = twoTeams(); m.setKit("Red", "Netherite"); m.startWar("Red", "Blue");
        TeamModel l = TeamModel.load(m.save());
        ok(l.get("Red").bots.size() == 10 && l.get("Red").king.equals("kingred") && "Netherite".equals(l.get("Red").kit), "teams survive save/load");
        ok(l.enemies("R1", "B1") && l.state() == TeamModel.WarState.WAR_ACTIVE, "war survives save/load");
        TeamModel bad = TeamModel.load(List.of("garbage", "team;Zed;;;", "team;;;;", "war;x"));
        ok(bad.get("Zed") != null && bad.all().size() == 1, "damaged lines are skipped");
    }

    static void distributor() {
        // 10 bots, 5 players, all at similar distance: distribution must use every player
        int[] load = new int[5];
        for (int bot = 0; bot < 10; bot++) {
            List<TargetDistributor.Cand> cs = new ArrayList<>();
            for (int p = 0; p < 5; p++) cs.add(new TargetDistributor.Cand(id(p), 20 + p * 2 + bot % 3, true, load[p]));
            load[TargetDistributor.pick(cs).hashCode() == 0 ? 0 : (int) TargetDistributor.pick(cs).getLeastSignificantBits()]++;
        }
        int max = 0, min = 99; for (int l : load) { max = Math.max(max, l); min = Math.min(min, l); }
        ok(min >= 1 && max <= 3, "10 bots spread over 5 players, loads=" + Arrays.toString(load));
        // not simply "first detected"
        List<TargetDistributor.Cand> same = List.of(new TargetDistributor.Cand(id(1), 30, true, 4), new TargetDistributor.Cand(id(2), 30, true, 0));
        ok(TargetDistributor.pick(same).equals(id(2)), "a free player beats an overloaded one at equal distance");
        ok(TargetDistributor.pick(List.of(new TargetDistributor.Cand(id(1), 5, true, 1), new TargetDistributor.Cand(id(2), 90, true, 0))).equals(id(1)), "a much nearer player still wins");
        ok(TargetDistributor.pick(List.of(new TargetDistributor.Cand(id(1), 10, false, 0), new TargetDistributor.Cand(id(2), 10, true, 0))).equals(id(2)), "visible beats hidden");
        ok(TargetDistributor.pick(List.of()) == null, "no candidates -> null");
        ok(TargetDistributor.pick(List.of(new TargetDistributor.Cand(id(9), 10, true, 0), new TargetDistributor.Cand(id(3), 10, true, 0))).equals(id(3)), "deterministic tie-break");
        ok(!TargetDistributor.shouldRebalance(2, 0, 30) && TargetDistributor.shouldRebalance(4, 0, 30), "rebalance only when clearly lopsided");
        ok(!TargetDistributor.shouldRebalance(6, 0, 3), "no rebalance while in melee");
        ok(TargetDistributor.inRange(199 * 199, 200) && !TargetDistributor.inRange(201 * 201, 200), "200 block default range edge");
        ok(TargetDistributor.inRange(299 * 299, 300) && !TargetDistributor.inRange(301 * 301, 300), "custom range 300");
        ok(TargetDistributor.inRange(499 * 499, 500) && !TargetDistributor.inRange(501 * 501, 500), "custom range 500");
    }

    static void chooser() {
        UUID r = id(1), mn = id(2), w = id(3), p = id(4);
        var S = TargetChooser.Source.class;
        ok(TargetChooser.choose(null, null, r, mn, w, p).source() == TargetChooser.Source.RETALIATION, "retaliation first");
        ok(TargetChooser.choose(null, null, null, mn, w, p).source() == TargetChooser.Source.MANUAL, "manual before war");
        ok(TargetChooser.choose(null, null, null, null, w, p).source() == TargetChooser.Source.WAR, "war before people");
        ok(TargetChooser.choose(null, null, null, null, null, p).source() == TargetChooser.Source.PEOPLE, "people last");
        ok(TargetChooser.choose(null, null, null, null, null, null).target() == null, "nothing -> none");
        // sticky: a PEOPLE target is not swapped for another PEOPLE target
        ok(TargetChooser.choose(id(7), TargetChooser.Source.PEOPLE, null, null, null, p).target().equals(id(7)), "no flip-flop between equals");
        ok(TargetChooser.choose(id(7), TargetChooser.Source.WAR, null, null, w, p).target().equals(id(7)), "war target kept");
        ok(TargetChooser.choose(id(7), TargetChooser.Source.PEOPLE, null, mn, null, p).target().equals(mn), "manual assignment overrides a global target");
        ok(TargetChooser.choose(id(7), TargetChooser.Source.MANUAL, r, mn, null, p).target().equals(r), "retaliation overrides manual");
        ok(TargetChooser.choose(id(7), TargetChooser.Source.MANUAL, null, null, w, p).target().equals(id(7)), "global people never overwrites manual targeting");
        ok(TargetChooser.choose(id(7), TargetChooser.Source.PEOPLE, null, null, null, null).target().equals(id(7)), "keeps current if nothing better");
    }

    static void kits() {
        KitSpec red = new KitSpec("RedKit");
        ok(red.setArmorSet("netherite") == null && red.armor.size() == 4, "full netherite set");
        ok(red.enchant("armor", "protection", 1) == null, "protection I on all armor");
        ok(red.armor.values().stream().allMatch(e -> e.enchants.get("protection") == 1), "protection on every piece");
        ok(red.trim("armor", "sentry", "gold") == null && red.armor.get("boots").trimPattern.equals("sentry"), "trim on every piece");
        ok(red.trim("helmet", "vex", "amethyst") == null && red.armor.get("helmet").trimPattern.equals("vex") && red.armor.get("boots").trimPattern.equals("sentry"), "per-piece trim");
        ok(red.trim("armor", "nonsense", "gold") != null && red.trim("armor", "sentry", "nonsense") != null, "invalid trim refused");
        ok(red.setTool("sword", "netherite") == null && red.setTool("axe", "netherite") == null, "netherite sword + axe");
        ok(red.enchant("sword", "sharpness", 5) == null, "sharpness on the sword");
        ok(red.enchant("sword", "sharpness", 6) != null, "sharpness 6 refused");
        ok(red.enchant("helmet", "sharpness", 1) != null, "sharpness on armor refused");
        ok(red.enchant("boots", "feather_falling", 4) == null && red.enchant("helmet", "feather_falling", 1) != null, "feather falling boots only");
        ok(red.setItem("shield", 1) == null && red.setItem("golden_apple", 16) == null && red.setItem("ender_pearl", 16) == null
            && red.setItem("wind_charge", 32) == null && red.setItem("totem_of_undying", 3) == null, "consumables set");
        ok(red.setItem("diamond_block", 5) != null && red.setItem("golden_apple", 99999) != null, "unknown item / absurd count refused");
        ok(red.setItem("netherite_helmet", 1) != null, "armor must go through 'armor'");
        ok(red.setItem("golden_apple", 0) == null && red.items.stream().noneMatch(e -> e.item.equals("golden_apple")), "count 0 removes");
        red.setItem("golden_apple", 16);

        KitSpec blue = new KitSpec("BlueKit");
        blue.setArmorSet("diamond"); blue.enchant("armor", "protection", 1); blue.trim("armor", "coast", "lapis");
        blue.setTool("sword", "diamond"); blue.setTool("axe", "diamond"); blue.setItem("shield", 1);
        ok(blue.armor.get("chestplate").item.equals("diamond_chestplate") && blue.armor.get("chestplate").trimPattern.equals("coast"), "blue diamond kit differs from red");
        ok(!red.armor.get("boots").trimPattern.equals(blue.armor.get("boots").trimPattern), "different trims per team kit");
        ok(red.setArmorSet("wood") != null, "unknown material refused");
        ok(red.setPiece("boots", "iron") == null && red.armor.get("boots").item.equals("iron_boots") && red.armor.get("boots").enchants.containsKey("protection"), "changing a piece keeps its enchants");

        // save / load round trip of BOTH kits
        List<String> lines = new ArrayList<>(red.save()); lines.addAll(blue.save());
        Map<String, KitSpec> back = KitSpec.loadAll(lines);
        ok(back.size() == 2, "two kits loaded");
        KitSpec r2 = back.get("redkit");
        ok(r2.save().equals(red.save()), "red kit identical after save/load");
        ok(back.get("bluekit").save().equals(blue.save()), "blue kit identical after save/load");
        ok(r2.armor.get("helmet").trimPattern.equals("vex") && r2.armor.get("helmet").trimMaterial.equals("amethyst"), "trims persist");
        Map<String, KitSpec> junk = KitSpec.loadAll(List.of("item;5;x;;", "kit;Ok", "armor;helmet;bogus;;", "item;x;golden_apple;;", "item;2;golden_apple;protection=9;"));
        ok(junk.size() == 1 && junk.get("ok").armor.isEmpty(), "damaged / unknown entries skipped");
        ok(junk.get("ok").items.size() == 1 && junk.get("ok").items.get(0).enchants.isEmpty(), "out-of-range enchant dropped on load");
        ok(!KitSpec.validName("bad name") && KitSpec.validName("Warrior"), "kit name rule");
    }

    static void inventory() {
        KitSpec k = new KitSpec("K");
        k.setTool("sword", "netherite"); k.setTool("axe", "netherite"); k.setItem("shield", 1);
        k.setItem("golden_apple", 70); k.setItem("ender_pearl", 40); k.setItem("wind_charge", 64); k.setItem("totem_of_undying", 3);
        var p = InventoryPlanner.plan(k.items);
        ok(p.overflow() == 0, "everything fits");
        ok(p.placed().stream().anyMatch(x -> x.slot() == -1 && x.item().equals("shield")), "shield goes to the offhand");
        ok(p.placed().stream().filter(x -> x.item().equals("totem_of_undying")).allMatch(x -> x.slot() >= 0 && x.count() == 1), "totems are single items in slots");
        ok(p.placed().stream().filter(x -> x.item().equals("totem_of_undying")).count() == 3, "3 totems = 3 slots");
        ok(p.placed().stream().filter(x -> x.item().equals("ender_pearl")).mapToInt(InventoryPlanner.Placed::count).sum() == 40, "40 pearls kept");
        ok(p.placed().stream().filter(x -> x.item().equals("ender_pearl")).allMatch(x -> x.count() <= 16), "pearls stack to 16");
        ok(p.placed().stream().filter(x -> x.item().equals("golden_apple")).mapToInt(InventoryPlanner.Placed::count).sum() == 70, "70 golden apples = 64+6");
        ok(p.placed().stream().filter(x -> x.item().equals("golden_apple")).allMatch(x -> x.count() <= 64), "apples stack to 64");
        ok(p.placed().stream().noneMatch(x -> x.slot() >= 36), "no slot above 35");
        Set<Integer> used = new HashSet<>(); boolean dup = false;
        for (var x : p.placed()) if (x.slot() >= 0 && !used.add(x.slot())) dup = true;
        ok(!dup, "no slot used twice");
        ok(p.placed().stream().filter(x -> x.item().endsWith("_sword")).findFirst().get().slot() == 0, "sword in hotbar slot 0");
        ok(p.placed().stream().filter(x -> x.item().endsWith("_axe")).findFirst().get().slot() == 1, "axe in hotbar slot 1");

        KitSpec t = new KitSpec("T"); t.setItem("totem_of_undying", 2);
        var q = InventoryPlanner.plan(t.items);
        ok(q.placed().stream().anyMatch(x -> x.slot() == -1 && x.item().equals("totem_of_undying")), "no shield: one totem in the offhand");

        KitSpec big = new KitSpec("B"); big.setItem("golden_apple", 64 * 36); big.setItem("ender_pearl", 16 * 36);
        var o = InventoryPlanner.plan(big.items);
        ok(o.overflow() > 0 && o.placed().stream().noneMatch(x -> x.slot() >= 36), "too much -> overflow reported, never invalid slots");
    }

    static void scale() {
        TeamModel m = new TeamModel(); m.create("A"); m.create("B");
        for (int i = 0; i < 2000; i++) { m.addBot("A", "a" + i); m.addBot("B", "b" + i); }
        m.startWar("A", "B");
        long t = System.nanoTime(); int e = 0;
        for (int i = 0; i < 200000; i++) if (m.enemies("a" + (i % 2000), "b" + (i % 1999))) e++;
        double ms = (System.nanoTime() - t) / 1e6;
        ok(e == 200000 && ms < 1500, "200k enemy checks fast (" + (int) ms + " ms)");
    }
}
