package com.pixy.bot;

/**
 * Stage 11 (pure logic): the recorded route of ONE player, as a polyline with a running arc length s (blocks walked).
 * Points are only stored when the player moved at least MIN_STEP, old points beyond maxLen are dropped (ring buffer, so a
 * Follow that runs for hours uses a fixed amount of memory), and a jump of more than TELEPORT blocks (teleport, dimension
 * change, death) starts a fresh route because it can not be walked.
 */
public final class PathTrail {
    public static final double MIN_STEP = 1.0;
    public static final double TELEPORT = 16.0;

    public record Near(double s, double dist) { }

    private final double maxLen;
    private double[] x, y, z, s;
    private int head, size;                 // oldest element index, element count (ring buffer)
    private double total;                   // arc length of the newest point

    public PathTrail(double maxLen) {
        this.maxLen = Math.max(20.0, maxLen);
        int cap = (int) Math.ceil(this.maxLen / MIN_STEP) + 8;
        x = new double[cap]; y = new double[cap]; z = new double[cap]; s = new double[cap];
    }

    public int size() { return size; }
    private int idx(int i) { return (head + i) % x.length; }
    public double headS() { return size == 0 ? 0 : s[idx(size - 1)]; }
    public double firstS() { return size == 0 ? 0 : s[idx(0)]; }
    public double headX() { return x[idx(size - 1)]; }
    public double headY() { return y[idx(size - 1)]; }
    public double headZ() { return z[idx(size - 1)]; }
    public void clear() { head = 0; size = 0; total = 0; }

    /** @return false if the point was not stored (too close to the previous one) */
    public boolean add(double px, double py, double pz) {
        if (size == 0) { push(px, py, pz, total); return true; }
        int l = idx(size - 1);
        double d = Math.sqrt((px - x[l]) * (px - x[l]) + (py - y[l]) * (py - y[l]) + (pz - z[l]) * (pz - z[l]));
        if (d < MIN_STEP) return false;
        if (d > TELEPORT) { clear(); push(px, py, pz, 0); return true; }      // discontinuity: new route
        total += d;
        push(px, py, pz, total);
        while (size > 2 && total - s[idx(1)] >= maxLen) { head = (head + 1) % x.length; size--; }   // drop what is older than maxLen
        return true;
    }

    private void push(double px, double py, double pz, double ss) {
        if (size == x.length) { head = (head + 1) % x.length; size--; }       // safety: never overflows
        int i = idx(size);
        x[i] = px; y[i] = py; z[i] = pz; s[i] = ss;
        size++;
    }

    /** interpolated position at arc length ss (clamped to the stored route); null if empty */
    public double[] pointAt(double ss) {
        if (size == 0) return null;
        if (ss <= s[idx(0)] || size == 1) return new double[]{x[idx(0)], y[idx(0)], z[idx(0)]};
        if (ss >= headS()) return new double[]{headX(), headY(), headZ()};
        int lo = 0, hi = size - 1;
        while (hi - lo > 1) { int m = (lo + hi) >>> 1; if (s[idx(m)] <= ss) lo = m; else hi = m; }
        int a = idx(lo), b = idx(hi);
        double f = (ss - s[a]) / Math.max(1e-9, s[b] - s[a]);
        return new double[]{x[a] + (x[b] - x[a]) * f, y[a] + (y[b] - y[a]) * f, z[a] + (z[b] - z[a]) * f};
    }

    /** the stored point closest to (px,py,pz) among those with fromS <= s <= toS; null if none */
    public Near nearest(double px, double py, double pz, double fromS, double toS) {
        Near best = null;
        for (int i = 0; i < size; i++) {
            int k = idx(i);
            if (s[k] < fromS || s[k] > toS) continue;
            double d = Math.sqrt((px - x[k]) * (px - x[k]) + (py - y[k]) * (py - y[k]) + (pz - z[k]) * (pz - z[k]));
            if (best == null || d < best.dist) best = new Near(s[k], d);
        }
        return best;
    }
}
