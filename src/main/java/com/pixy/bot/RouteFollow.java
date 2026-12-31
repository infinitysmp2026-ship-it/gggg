package com.pixy.bot;

/**
 * Stage 11 (pure logic): where ONE follower should walk, given the player's recorded route.
 * The bot has a fixed slot `behind` blocks (measured ALONG the route) behind the player. It never walks further ahead of
 * its own progress than `lookahead` blocks, so it passes through the recorded corners instead of cutting across; it holds
 * when it is already in its slot and never overtakes (progress > slot).
 */
public final class RouteFollow {
    public enum Mode { ROUTE, HOLD, CATCHUP, LOST }

    /** @param progress the bot's new progress along the route (arc length), carry it to the next call */
    public record Out(Mode mode, double x, double y, double z, double progress, boolean sprint) { }

    public static final double LOOKAHEAD = 4.0;
    public static final double ON_ROUTE = 4.0;      // closer than this to a route point = on the route
    public static final double LOST_DIST = 10.0;    // further than this from every point of the window = lost

    private RouteFollow() { }

    public static Out decide(PathTrail t, double bx, double by, double bz, double behind, double progress, double arrive) {
        if (t.size() < 2) return new Out(Mode.CATCHUP, 0, 0, 0, progress, false);
        double desired = t.headS() - behind;
        if (desired < t.firstS()) return new Out(Mode.CATCHUP, 0, 0, 0, progress, false);    // the route is not long enough yet

        if (Double.isNaN(progress)) {                                                         // first tick: find where on the route we are
            PathTrail.Near g = t.nearest(bx, by, bz, t.firstS(), t.headS());
            progress = g == null ? t.firstS() : g.s();
        }
        PathTrail.Near w = t.nearest(bx, by, bz, progress - 3.0, progress + 12.0);
        if (w != null && w.dist() <= ON_ROUTE) {
            progress = Math.max(progress, w.s());
        } else {
            PathTrail.Near g = t.nearest(bx, by, bz, t.firstS(), t.headS());                  // off the route: rejoin at the closest point
            if (g == null) return new Out(Mode.CATCHUP, 0, 0, 0, progress, false);
            if (g.dist() > LOST_DIST) {
                double[] p = t.pointAt(g.s());
                return new Out(Mode.LOST, p[0], p[1], p[2], g.s(), true);
            }
            double[] p = t.pointAt(g.s());
            return new Out(Mode.LOST, p[0], p[1], p[2], g.s(), g.dist() > 6.0);
        }
        if (progress > desired + 1.0) return new Out(Mode.HOLD, 0, 0, 0, progress, false);    // never overtake
        double targetS = Math.min(desired, progress + LOOKAHEAD);
        double[] p = t.pointAt(targetS);
        double d = Math.sqrt((p[0] - bx) * (p[0] - bx) + (p[1] - by) * (p[1] - by) + (p[2] - bz) * (p[2] - bz));
        if (targetS >= desired - 0.01 && d <= arrive) return new Out(Mode.HOLD, 0, 0, 0, progress, false);
        return new Out(Mode.ROUTE, p[0], p[1], p[2], progress, desired - progress > 8.0);
    }
}
