package com.groupride.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

/**
 * A breadcrumb trail: points at least {@link #SPACING} metres apart, each with the time the rider
 * arrived there and the last time they were still there (so stops are represented correctly).
 * The "head" is the latest fix, which may sit within SPACING of the last point.
 * Also used (without times) for a planned route.
 */
final class Trail {
    static final double SPACING = 30;

    int n;
    double[] lat = new double[512], lon = new double[512], cum = new double[512];
    long[] tArr = new long[512], tDep = new long[512];

    boolean hasHead;
    double headLat, headLon;
    long headT;

    static final class Match {
        int seg;
        double frac, d, cumAt;
        long timeAt;
    }

    private void ensure(int cap) {
        if (cap <= lat.length) return;
        int c = Math.max(cap, lat.length * 2);
        lat = Arrays.copyOf(lat, c);
        lon = Arrays.copyOf(lon, c);
        cum = Arrays.copyOf(cum, c);
        tArr = Arrays.copyOf(tArr, c);
        tDep = Arrays.copyOf(tDep, c);
    }

    void appendPoint(double la, double lo, long ta, long td) {
        ensure(n + 1);
        lat[n] = la;
        lon[n] = lo;
        tArr[n] = ta;
        tDep[n] = td;
        cum[n] = n == 0 ? 0 : cum[n - 1] + Geo.dist(lat[n - 1], lon[n - 1], la, lo);
        n++;
    }

    /** Adds a live fix. Fixes not newer than the current head are ignored. */
    void addFix(double la, double lo, long t) {
        if (hasHead && t <= headT) return;
        hasHead = true;
        headLat = la;
        headLon = lo;
        headT = t;
        if (n > 0 && Geo.dist(lat[n - 1], lon[n - 1], la, lo) < SPACING) {
            if (t > tDep[n - 1]) tDep[n - 1] = t;
        } else {
            appendPoint(la, lo, t, t);
        }
    }

    private static final class P {
        final double la, lo;
        final long ta, td;
        P(double la, double lo, long ta, long td) { this.la = la; this.lo = lo; this.ta = ta; this.td = td; }
    }

    /** Merges points (e.g. a backfilled track received after a signal gap) into this trail. */
    void merge(double[] mla, double[] mlo, long[] mta, long[] mtd, int m) {
        if (m == 0) return;
        ArrayList<P> all = new ArrayList<>(n + m);
        for (int i = 0; i < n; i++) all.add(new P(lat[i], lon[i], tArr[i], tDep[i]));
        for (int i = 0; i < m; i++) all.add(new P(mla[i], mlo[i], mta[i], Math.max(mta[i], mtd[i])));
        Collections.sort(all, (a, b) -> Long.compare(a.ta, b.ta));
        n = 0;
        for (P p : all) {
            if (n > 0 && Geo.dist(lat[n - 1], lon[n - 1], p.la, p.lo) < SPACING) {
                if (p.td > tDep[n - 1]) tDep[n - 1] = p.td;
            } else {
                appendPoint(p.la, p.lo, p.ta, p.td);
            }
        }
        if (!hasHead || tDep[n - 1] > headT) {
            hasHead = true;
            headLat = lat[n - 1];
            headLon = lon[n - 1];
            headT = tDep[n - 1];
        } else if (Geo.dist(lat[n - 1], lon[n - 1], headLat, headLon) >= SPACING) {
            appendPoint(headLat, headLon, headT, headT);
        }
    }

    boolean headDistinct() {
        return hasHead && n > 0 && (headLat != lat[n - 1] || headLon != lon[n - 1]);
    }

    /** Total distance along the trail up to the head, in metres. */
    double length() {
        if (n == 0) return 0;
        return cum[n - 1] + (headDistinct() ? Geo.dist(lat[n - 1], lon[n - 1], headLat, headLon) : 0);
    }

    private int segCount() {
        return n == 0 ? 0 : (n - 1) + (headDistinct() ? 1 : 0);
    }

    private Match fill(int i, double f, double d) {
        Match m = new Match();
        m.seg = i;
        m.frac = f;
        m.d = d;
        double segLen;
        long tEnd;
        if (i == n - 1) {
            segLen = Geo.dist(lat[i], lon[i], headLat, headLon);
            tEnd = headT;
        } else {
            segLen = cum[i + 1] - cum[i];
            tEnd = tArr[i + 1];
        }
        m.cumAt = cum[i] + f * segLen;
        long t0 = tDep[i];
        m.timeAt = tEnd > t0 ? t0 + (long) (f * (tEnd - t0)) : t0;
        return m;
    }

    private void segment(int i, double la, double lo, double[] out) {
        double bla, blo;
        if (i == n - 1) { bla = headLat; blo = headLon; } else { bla = lat[i + 1]; blo = lon[i + 1]; }
        Geo.project(la, lo, lat[i], lon[i], bla, blo, out);
    }

    /**
     * Finds where the trail passes within {@code th} metres of the point, preferring the most
     * recent pass (scans backwards and stops after the first matching stretch).
     */
    Match matchLatest(double la, double lo, double th) {
        if (n == 0) return null;
        int sc = segCount();
        if (sc == 0) {
            double d = Geo.dist(la, lo, lat[0], lon[0]);
            return d <= th ? fill(0, 0, d) : null;
        }
        double[] tmp = new double[2];
        int bestI = -1;
        double bestF = 0, bestD = Double.MAX_VALUE;
        boolean found = false;
        for (int i = sc - 1; i >= 0; i--) {
            segment(i, la, lo, tmp);
            if (tmp[1] <= th) {
                found = true;
                if (tmp[1] < bestD) { bestD = tmp[1]; bestI = i; bestF = tmp[0]; }
            } else if (found) {
                break;
            }
        }
        return bestI < 0 ? null : fill(bestI, bestF, bestD);
    }

    /** Closest point anywhere on the trail within {@code th} metres (used for planned routes). */
    Match matchNearest(double la, double lo, double th) {
        if (n == 0) return null;
        int sc = segCount();
        if (sc == 0) {
            double d = Geo.dist(la, lo, lat[0], lon[0]);
            return d <= th ? fill(0, 0, d) : null;
        }
        double[] tmp = new double[2];
        int bestI = -1;
        double bestF = 0, bestD = Double.MAX_VALUE;
        for (int i = 0; i < sc; i++) {
            segment(i, la, lo, tmp);
            if (tmp[1] < bestD) { bestD = tmp[1]; bestI = i; bestF = tmp[0]; }
        }
        return bestD <= th ? fill(bestI, bestF, bestD) : null;
    }

    /** Average speed (m/s) over roughly the last {@code windowMs}, or -1 if not enough data. */
    double recentSpeed(long windowMs) {
        if (!hasHead || n == 0) return -1;
        long since = headT - windowMs;
        int k = n - 1;
        while (k > 0 && tArr[k - 1] >= since) k--;
        long dt = headT - tArr[k];
        if (dt < 60_000) return -1;
        return (length() - cum[k]) / (dt / 1000.0);
    }

    /** Time the rider stopped at the current spot, or -1 if moving / stopped less than 90 s. */
    long stoppedSince() {
        if (!hasHead || n == 0) return -1;
        long dwell = headT - tArr[n - 1];
        return dwell >= 90_000 ? tArr[n - 1] : -1;
    }

    /** First point index whose departure time is at or after {@code t}. */
    int indexSince(long t) {
        int k = n - 1;
        while (k > 0 && tDep[k - 1] >= t) k--;
        return Math.max(k, 0);
    }
}
