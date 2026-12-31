import com.pixy.bot.*;
import java.util.*;

/**
 * PvP difficulty tests (pure logic). The Minecraft rules are reproduced in a tiny simulator: a vanilla jump
 * (initial 0.42, gravity 0.08, drag 0.98), the attack-cooldown strength (t+0.5)/delay, damage scaling 0.2+0.8*s^2 and the
 * 1.5x critical bonus (falling, not on ground, strength > 0.9). Damage numbers are NEVER changed by the difficulty.
 */
public class PvpTest {
    static int checks = 0, fails = 0;
    static void ok(boolean c, String m) { checks++; if (!c) { fails++; System.out.println("FAIL: " + m); } }

    static final class Stats {
        double dmg, secs; int hits, crits, airSwings, jumps, jumpsWhileAirborne, weakHits, ticks;
        double minStrengthAtHit = 9;
        double dps() { return dmg / secs; }
        double critRate() { return hits == 0 ? 0 : (double) crits / hits; }
        double missRate() { int sw = hits + airSwings; return sw == 0 ? 0 : (double) airSwings / sw; }
    }

    /** one fight of `ticks` ticks against a target in reach */
    static Stats sim(PvpSkill skill, long seed, float cd, double base, int ticks, boolean useNew) {
        AttackPlanner pl = new AttackPlanner(seed);
        pl.setSkill(skill);
        Random r = new Random(seed);
        Stats s = new Stats(); s.secs = ticks / 20.0;
        double y = 0, vy = 0, fall = 0; boolean grounded = true;
        int since = 100, oldJumpCd = 0, oldReaction = -1, oldReady = 0;
        for (int t = 0; t < ticks; t++) {
            float str = Math.min(1f, (since + 0.5f) / cd);
            boolean falling = !grounded && vy < -0.01;
            AttackPlanner.Action a;
            if (useNew) {
                a = pl.decide(new AttackPlanner.In(str, cd, grounded, !grounded && fall > 0, true, true, false, false));   // falling == fallDistance > 0 (vanilla crit rule)
            } else {                                   // the Stage 5 logic, ported 1:1 (distance 2.5 blocks = inReach, d2 > 2.25)
                a = AttackPlanner.Action.NONE;
                if (oldJumpCd > 0) oldJumpCd--;
                if (str < 0.95f) {
                    oldReady = 0; oldReaction = -1;
                    if (grounded && str >= 0.3f && oldJumpCd == 0) { a = AttackPlanner.Action.JUMP; oldJumpCd = 20; }
                } else {
                    oldReady++;
                    if (oldReaction < 0) oldReaction = 1 + r.nextInt(3);
                    if (oldReaction > 0) oldReaction--;
                    else {
                        boolean wantsCrit = oldReady < 15;
                        if (wantsCrit && grounded) { if (oldJumpCd == 0) { a = AttackPlanner.Action.JUMP; oldJumpCd = 20; } }
                        else if (wantsCrit && !falling) { }
                        else { a = AttackPlanner.Action.SWING; oldReaction = -1; oldReady = 0; }
                    }
                }
            }
            if (a == AttackPlanner.Action.JUMP) {
                s.jumps++;
                if (!grounded) s.jumpsWhileAirborne++;
                else { vy = 0.42; grounded = false; }
            } else if (a == AttackPlanner.Action.SWING) {
                boolean crit = !grounded && fall > 0 && str > 0.9f;
                double d = base * (0.2 + str * str * 0.8) * (crit ? 1.5 : 1.0);
                s.dmg += d; s.hits++; if (crit) s.crits++;
                if (str < 0.9f) s.weakHits++;
                s.minStrengthAtHit = Math.min(s.minStrengthAtHit, str);
                since = 0;
            } else if (a == AttackPlanner.Action.SWING_AIR) { s.airSwings++; since = 0; }
            if (!grounded) {                                   // vanilla vertical physics
                double ny = y + vy;
                if (ny < y) fall += y - ny;
                y = ny; vy = (vy - 0.08) * 0.98;
                if (y <= 0) { y = 0; vy = 0; grounded = true; fall = 0; }
            }
            since++;
        }
        return s;
    }

    static Stats avg(PvpSkill k, float cd, double base, boolean useNew) {
        Stats t = new Stats();
        int n = 40;
        for (int seed = 1; seed <= n; seed++) {
            Stats s = sim(k, seed, cd, base, 2400, useNew);
            t.dmg += s.dmg; t.hits += s.hits; t.crits += s.crits; t.airSwings += s.airSwings; t.jumps += s.jumps;
            t.jumpsWhileAirborne += s.jumpsWhileAirborne; t.weakHits += s.weakHits; t.secs += s.secs;
            t.minStrengthAtHit = Math.min(t.minStrengthAtHit, s.minStrengthAtHit);
        }
        return t;
    }

    public static void main(String[] a) {
        parse(); fights(); discipline(); movementParams();
        System.out.println(fails == 0 ? "ALL PVP TESTS PASSED (" + checks + " checks)" : fails + " FAILED of " + checks);
        if (fails > 0) System.exit(1);
    }

    static void parse() {
        ok(PvpSkill.DEFAULT == PvpSkill.MEDIUM, "MEDIUM is the default");
        ok(PvpSkill.parse(null) == PvpSkill.MEDIUM && PvpSkill.parse("garbage") == PvpSkill.MEDIUM && PvpSkill.parse("") == PvpSkill.MEDIUM, "unknown / empty -> MEDIUM");
        ok(PvpSkill.parse("EXTREME") == PvpSkill.EXTREME && PvpSkill.parse("1") == PvpSkill.EXTREME, "extreme / 1");
        ok(PvpSkill.parse("Higher") == PvpSkill.HIGHER && PvpSkill.parse("2") == PvpSkill.HIGHER, "higher / 2");
        ok(PvpSkill.parse("medium") == PvpSkill.MEDIUM && PvpSkill.parse("3") == PvpSkill.MEDIUM, "medium / 3");
        ok(PvpSkill.values().length == 3, "exactly three levels");
        ok(PvpSkill.EXTREME.level() == 1 && PvpSkill.HIGHER.level() == 2 && PvpSkill.MEDIUM.level() == 3, "level numbers 1/2/3");
        ok(PvpSkill.isValid("extreme") && PvpSkill.isValid("2") && !PvpSkill.isValid("hard"), "validation");
        for (var f : PvpSkill.class.getDeclaredFields())
            ok(!f.getName().toLowerCase().contains("damage") && !f.getName().toLowerCase().contains("health"), "no damage/health fields in a skill: " + f.getName());
    }

    static void fights() {
        for (float[] w : new float[][]{{12.5f, 7f}, {20f, 10f}}) {                 // diamond sword, netherite axe
            String wn = w[0] < 15 ? "sword" : "axe";
            Stats ex = avg(PvpSkill.EXTREME, w[0], w[1], true), hi = avg(PvpSkill.HIGHER, w[0], w[1], true), me = avg(PvpSkill.MEDIUM, w[0], w[1], true);
            Stats old = avg(PvpSkill.EXTREME, w[0], w[1], false);
            System.out.printf("[%s] DPS  old=%.2f  EXTREME=%.2f (crit %.0f%%)  HIGHER=%.2f (crit %.0f%%, miss %.0f%%)  MEDIUM=%.2f (crit %.0f%%, miss %.0f%%, weak hits %.0f%%)%n",
                wn, old.dps(), ex.dps(), ex.critRate() * 100, hi.dps(), hi.critRate() * 100, hi.missRate() * 100,
                me.dps(), me.critRate() * 100, me.missRate() * 100, 100.0 * me.weakHits / Math.max(1, me.hits));
            ok(ex.dps() > hi.dps() && hi.dps() > me.dps(), wn + ": DPS order EXTREME > HIGHER > MEDIUM");
            ok(ex.dps() > old.dps() * 1.15, wn + ": the new timing out-damages the old one by 15%+ (" + String.format("%.2f vs %.2f", ex.dps(), old.dps()) + ")");
            ok(ex.critRate() >= 0.85, wn + ": EXTREME crits >= 85% (" + String.format("%.2f", ex.critRate()) + ")");
            ok(hi.critRate() >= 0.50 && hi.critRate() <= 0.85, wn + ": HIGHER crits 50-85%");
            ok(me.critRate() >= 0.08 && me.critRate() <= 0.40, wn + ": MEDIUM crits only occasionally (" + String.format("%.2f", me.critRate()) + ")");
            ok(old.critRate() < ex.critRate(), wn + ": old logic crit rate lower than the new EXTREME (" + String.format("%.2f", old.critRate()) + ")");
            ok(me.dps() <= ex.dps() * 0.70, wn + ": MEDIUM DPS <= 70% of EXTREME (" + String.format("%.2f of %.2f", me.dps(), ex.dps()) + ")");
            ok(me.dps() >= ex.dps() * 0.30, wn + ": MEDIUM is not useless (>= 30% of EXTREME)");
            ok(ex.missRate() == 0.0, wn + ": EXTREME never misses");
            ok(me.missRate() >= 0.12 && me.missRate() <= 0.25, wn + ": MEDIUM misses some swings (" + String.format("%.2f", me.missRate()) + ")");
            ok(ex.minStrengthAtHit >= 0.97 && hi.minStrengthAtHit >= 0.92, wn + ": EXTREME/HIGHER respect the cooldown");
            ok(me.minStrengthAtHit >= 0.50, wn + ": MEDIUM never swings below 50% cooldown");
            ok(me.weakHits > 0 && ex.weakHits == 0 && hi.weakHits == 0, wn + ": only MEDIUM sometimes hits before the cooldown is full (imperfect timing)");
            // medium must be much slower in attack pace than extreme
            ok(me.hits < ex.hits, wn + ": MEDIUM attacks less often than EXTREME");
        }
    }

    static void discipline() {
        for (PvpSkill k : PvpSkill.values()) {
            Stats s = avg(k, 12.5f, 7, true);
            ok(s.jumpsWhileAirborne == 0, k + ": never jumps while airborne");
            double jumpsPerHit = (double) s.jumps / Math.max(1, s.hits + s.airSwings);
            ok(jumpsPerHit <= 1.1, k + ": about one jump per attack at most (" + String.format("%.2f", jumpsPerHit) + ")");
        }
        Stats medium = avg(PvpSkill.MEDIUM, 12.5f, 7, true);
        ok((double) medium.jumps / (medium.hits + medium.airSwings) < 0.6, "MEDIUM does not jump on every attack");

        // no crit plan when the target is weak / busy, when crits are off, or out of reach
        for (PvpSkill k : PvpSkill.values()) {
            AttackPlanner p = new AttackPlanner(7); p.setSkill(k);
            int jumps = 0;
            for (int t = 0; t < 500; t++) {
                float str = Math.min(1f, (t % 13 + 0.5f) / 12.5f);
                if (p.decide(new AttackPlanner.In(str, 12.5f, true, false, true, true, true, false)) == AttackPlanner.Action.JUMP) jumps++;
            }
            ok(jumps == 0, k + ": no jump-crit plan against a weak / eating target");
            p = new AttackPlanner(8); p.setSkill(k); jumps = 0;
            for (int t = 0; t < 500; t++) {
                float str = Math.min(1f, (t % 13 + 0.5f) / 12.5f);
                if (p.decide(new AttackPlanner.In(str, 12.5f, true, false, true, false, false, false)) == AttackPlanner.Action.JUMP) jumps++;
            }
            ok(jumps == 0, k + ": no jump when crits are not possible (water / ladder / criticals off)");
            p = new AttackPlanner(9); p.setSkill(k);
            boolean acted = false;
            for (int t = 0; t < 300; t++)
                if (p.decide(new AttackPlanner.In(1f, 12.5f, true, false, false, true, false, false)) != AttackPlanner.Action.NONE) acted = true;
            ok(!acted, k + ": does nothing while out of reach");
        }
        // invulnerable target: EXTREME / HIGHER wait, MEDIUM wastes swings
        AttackPlanner ex = new AttackPlanner(3); ex.setSkill(PvpSkill.EXTREME);
        boolean swung = false;
        for (int t = 0; t < 200; t++) { var a = ex.decide(new AttackPlanner.In(1f, 12.5f, true, false, true, false, false, true)); if (a == AttackPlanner.Action.SWING || a == AttackPlanner.Action.SWING_AIR) swung = true; }
        ok(!swung, "EXTREME does not swing into an invulnerable target");
        AttackPlanner me = new AttackPlanner(3); me.setSkill(PvpSkill.MEDIUM);
        swung = false;
        for (int t = 0; t < 200; t++) { var a = me.decide(new AttackPlanner.In(1f, 12.5f, true, false, true, false, false, true)); if (a == AttackPlanner.Action.SWING || a == AttackPlanner.Action.SWING_AIR) swung = true; }
        ok(swung, "MEDIUM sometimes wastes a swing into invulnerability");
        // changing the level mid-fight changes behaviour at once
        AttackPlanner sw = new AttackPlanner(5);
        sw.setSkill(PvpSkill.EXTREME); ok(sw.skill() == PvpSkill.EXTREME, "skill can be switched");
        sw.setSkill(PvpSkill.MEDIUM); ok(sw.skill() == PvpSkill.MEDIUM, "and back");
        // determinism per seed
        Stats a1 = sim(PvpSkill.MEDIUM, 11, 12.5f, 7, 1200, true), a2 = sim(PvpSkill.MEDIUM, 11, 12.5f, 7, 1200, true);
        ok(a1.dmg == a2.dmg && a1.hits == a2.hits, "same seed, same fight");
        Stats b1 = sim(PvpSkill.MEDIUM, 12, 12.5f, 7, 1200, true);
        ok(b1.dmg != a1.dmg || b1.hits != a1.hits, "different bots fight differently (no robotic identical pattern)");
    }

    static void movementParams() {
        ok(PvpSkill.EXTREME.strafeMax < PvpSkill.MEDIUM.strafeMin + 1 || PvpSkill.EXTREME.strafeMin < PvpSkill.MEDIUM.strafeMin, "extreme changes direction more often");
        ok(PvpSkill.MEDIUM.stillChance > PvpSkill.HIGHER.stillChance && PvpSkill.HIGHER.stillChance >= PvpSkill.EXTREME.stillChance, "medium stands still more often");
        ok(PvpSkill.MEDIUM.blockChance < PvpSkill.HIGHER.blockChance && PvpSkill.HIGHER.blockChance < PvpSkill.EXTREME.blockChance + 1e-9, "shield use scales with skill");
        ok(PvpSkill.MEDIUM.reactMin > PvpSkill.HIGHER.reactMax && PvpSkill.HIGHER.reactMin >= PvpSkill.EXTREME.reactMin, "reaction time order");
    }
}
