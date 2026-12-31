package com.pixy.bot;

import java.util.*;

/** Stage 11 (pure logic): explicit one-on-one duels by lower-case name. A name has at most ONE opponent. */
public final class DuelModel {
    private final Map<String, String> opp = new HashMap<>();

    private static String k(String s) { return s.toLowerCase(Locale.ROOT); }

    /** @return false if a == b (self-duel) */
    public boolean start(String a, String b) {
        if (a == null || b == null || k(a).equals(k(b))) return false;
        end(a); end(b);
        opp.put(k(a), k(b));
        opp.put(k(b), k(a));
        return true;
    }

    /** A duel where only `fighter` attacks (the other side is a real player who just defends himself). */
    public boolean startOneSided(String fighter, String enemy) {
        if (fighter == null || enemy == null || k(fighter).equals(k(enemy))) return false;
        end(fighter);
        opp.put(k(fighter), k(enemy));
        return true;
    }

    public String opponentOf(String name) { return opp.get(k(name)); }
    /** do these two explicitly duel (in either direction)? */
    public boolean dueling(String a, String b) { return k(b).equals(opp.get(k(a))) || k(a).equals(opp.get(k(b))); }
    public boolean has(String name) { return opp.containsKey(k(name)); }

    /** ends every duel this name is part of. @return names that lost their duel (including the given one) */
    public List<String> end(String name) {
        List<String> out = new ArrayList<>();
        String n = k(name);
        if (opp.remove(n) != null) out.add(n);
        for (Iterator<Map.Entry<String, String>> it = opp.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (e.getValue().equals(n)) { out.add(e.getKey()); it.remove(); }
        }
        return out;
    }

    public void clear() { opp.clear(); }
    public int size() { return opp.size(); }
    public Set<String> names() { return Collections.unmodifiableSet(opp.keySet()); }
}
