package com.pixy.bot;

import java.util.*;

/**
 * Stage 10 (pure logic, no Minecraft types): teams, kings, membership and war state.
 * Everything is keyed by lower-case player/bot NAME, because bots and real players share one name space and a
 * king may be offline when the team is set up.
 */
public final class TeamModel {
    public enum WarState { PEACE, WAR_ACTIVE, WAR_ENDED }

    public static final class Team {
        public final String name;                       // display name, original case
        public String king;                             // lower-case name (real player OR bot) or null
        public String leader;                           // lower-case name (real player OR bot) or null
        public String kit;                              // kit name or null
        public final Set<String> bots = new LinkedHashSet<>();
        Team(String name) { this.name = name; }
    }

    private final Map<String, Team> teams = new LinkedHashMap<>();       // key = lower-case team name
    private final Map<String, String> memberOf = new HashMap<>();        // lower-case member -> lower-case team key
    private final Set<String> wars = new LinkedHashSet<>();              // "a|b" with a<b
    private boolean everWar;

    private static String k(String s) { return s.toLowerCase(Locale.ROOT); }
    private static String pair(String a, String b) { return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a; }

    public static boolean validName(String n) { return n != null && n.matches("[A-Za-z0-9_]{1,16}"); }

    public boolean create(String name) {
        if (!validName(name) || teams.containsKey(k(name))) return false;
        teams.put(k(name), new Team(name));
        return true;
    }

    public boolean delete(String name) {
        Team t = teams.remove(k(name));
        if (t == null) return false;
        memberOf.values().removeIf(v -> v.equals(k(name)));
        wars.removeIf(w -> Arrays.asList(w.split("\\|")).contains(k(name)));
        return true;
    }

    public Team get(String name) { return name == null ? null : teams.get(k(name)); }
    public Collection<Team> all() { return Collections.unmodifiableCollection(teams.values()); }

    /** A member can only be in one team: joining moves it. A king is also a member. */
    public boolean addBot(String team, String bot) {
        Team t = get(team);
        if (t == null || bot == null) return false;
        removeBot(bot);
        t.bots.add(k(bot));
        memberOf.put(k(bot), k(team));
        return true;
    }

    public void removeBot(String bot) {
        String key = memberOf.get(k(bot));
        if (key == null) return;
        Team t = teams.get(key);
        if (t != null) { t.bots.remove(k(bot)); if (k(bot).equals(t.king)) t.king = null; if (k(bot).equals(t.leader)) t.leader = null; }
        memberOf.remove(k(bot));
    }

    /** One king per team; a player can only be king/member of one team. */
    public boolean setKing(String team, String player) {
        Team t = get(team);
        if (t == null || !validName(player)) return false;
        String old = t.king;
        boolean wasLeader = k(player).equals(t.leader);
        if (old != null && !old.equals(k(player)) && !t.bots.contains(old) && !old.equals(t.leader)) memberOf.remove(old);
        removeBot(player);
        t.king = k(player);
        if (wasLeader) t.leader = k(player);
        memberOf.put(k(player), k(team));
        return true;
    }

    /** A leader is a member too (a bot leader stays in the bot list). Real players and bots may lead. */
    public boolean setLeader(String team, String who) {
        Team t = get(team);
        if (t == null || !validName(who)) return false;
        Team cur = teamOf(who);
        if (cur != null && cur != t) removeBot(who);
        if (t.leader != null && !t.leader.equals(k(who)) && !t.bots.contains(t.leader) && !t.leader.equals(t.king)) memberOf.remove(t.leader);
        t.leader = k(who);
        memberOf.put(k(who), k(team));
        return true;
    }

    /** bots + king + leader (lower-case names, no duplicates) */
    public List<String> allMembers(Team t) {
        LinkedHashSet<String> s = new LinkedHashSet<>(t.bots);
        if (t.king != null) s.add(t.king);
        if (t.leader != null) s.add(t.leader);
        return new ArrayList<>(s);
    }

    public boolean isKingOrLeader(String name) {
        Team t = teamOf(name);
        return t != null && (k(name).equals(t.king) || k(name).equals(t.leader));
    }

    public void setKit(String team, String kit) { Team t = get(team); if (t != null) t.kit = kit; }

    /** @return the team of a bot or king (null = no team) */
    public Team teamOf(String member) {
        if (member == null) return null;
        String key = memberOf.get(k(member));
        return key == null ? null : teams.get(key);
    }

    public boolean sameTeam(String a, String b) {
        Team x = teamOf(a), y = teamOf(b);
        return x != null && x == y;
    }

    // ---------------------------------------------------------------- war
    public boolean startWar(String a, String b) {
        Team x = get(a), y = get(b);
        if (x == null || y == null || x == y) return false;
        wars.add(pair(k(x.name), k(y.name)));
        everWar = true;
        return true;
    }

    /** Every pair of existing teams fights (used by the God Horn). @return pairs started */
    public int startWarAll() {
        List<Team> l = new ArrayList<>(teams.values());
        int n = 0;
        for (int i = 0; i < l.size(); i++)
            for (int j = i + 1; j < l.size(); j++) if (startWar(l.get(i).name, l.get(j).name)) n++;
        return n;
    }

    public int stopWar() { int n = wars.size(); wars.clear(); return n; }

    public boolean atWar(String teamA, String teamB) {
        return get(teamA) != null && get(teamB) != null && wars.contains(pair(k(teamA), k(teamB)));
    }

    public WarState state() { return !wars.isEmpty() ? WarState.WAR_ACTIVE : everWar ? WarState.WAR_ENDED : WarState.PEACE; }

    /** Enemies = both on teams, different teams, those teams at war. Loyalty is checked FIRST, always. */
    public boolean enemies(String a, String b) {
        Team x = teamOf(a), y = teamOf(b);
        if (x == null || y == null || x == y) return false;
        return wars.contains(pair(k(x.name), k(y.name)));
    }

    /** May `attacker` choose `victim` as a target at all? Never a teammate. */
    public boolean mayTarget(String attacker, String victim) { return !sameTeam(attacker, victim); }

    /** Is some war involving this member's team running? */
    public boolean atWarAny(String member) {
        Team t = teamOf(member);
        if (t == null) return false;
        for (String w : wars) if (Arrays.asList(w.split("\\|")).contains(k(t.name))) return true;
        return false;
    }

    // ---------------------------------------------------------------- persistence (plain text)
    public List<String> save() {
        List<String> out = new ArrayList<>();
        for (Team t : teams.values())
            out.add("team;" + t.name + ";" + (t.king == null ? "" : t.king) + ";" + (t.kit == null ? "" : t.kit)
                + ";" + String.join(",", t.bots) + ";" + (t.leader == null ? "" : t.leader));
        for (String w : wars) out.add("war;" + w);
        return out;
    }

    public static TeamModel load(List<String> lines) {
        TeamModel m = new TeamModel();
        for (String line : lines) {
            String[] p = line.split(";", -1);
            try {
                if (p[0].equals("team") && p.length >= 5 && m.create(p[1])) {
                    if (!p[2].isEmpty()) m.setKing(p[1], p[2]);
                    if (!p[3].isEmpty()) m.setKit(p[1], p[3]);
                    for (String b : p[4].split(",")) if (!b.isEmpty()) m.addBot(p[1], b);
                    if (p.length >= 6 && !p[5].isEmpty()) m.setLeader(p[1], p[5]);
                } else if (p[0].equals("war") && p.length >= 2) {
                    String[] ab = p[1].split("\\|");
                    if (ab.length == 2) m.startWar(ab[0], ab[1]);
                }
            } catch (RuntimeException ignored) { /* a damaged line is skipped, never fatal */ }
        }
        return m;
    }
}
