package com.groupride.app;

/**
 * Works out how far another rider is ahead of / behind me.
 *
 * 1. Trail match (best): if the other rider is on the road I already rode, they are behind me —
 *    the distance is measured along my own breadcrumb trail and the time gap is how long ago I
 *    was at their current spot (like race timing). And vice versa if I am on their trail.
 * 2. Planned route: if trails don't overlap (late join, long signal loss) but a destination is
 *    set, both riders are placed on the route and the along-route difference is used.
 * 3. Otherwise straight-line distance only.
 */
final class GapEngine {
    static final double TRAIL_TH = 120;     // m: how close to a trail counts as "on it"
    static final double TOGETHER = 80;      // m
    static final double ROUTE_TH = 5000;    // m: max distance from the planned route

    static final int AHEAD = 1, BEHIND = -1, NONE = 0;

    static final class Gap {
        int dir = NONE;          // AHEAD: other rider is ahead of me
        double meters = -1;
        long seconds = -1;
        boolean approx;
        String method = "none";  // trail | route | together | direct | none
    }

    private GapEngine() {}

    static Gap compute(Trail me, Trail other, Trail route) {
        Gap g = new Gap();
        if (!me.hasHead || !other.hasHead) return g;

        Trail.Match oOnMine = me.matchLatest(other.headLat, other.headLon, TRAIL_TH);
        Trail.Match meOnTheirs = other.matchLatest(me.headLat, me.headLon, TRAIL_TH);
        if (oOnMine != null || meOnTheirs != null) {
            double behind = oOnMine != null ? me.length() - oOnMine.cumAt : -1;
            double ahead = meOnTheirs != null ? other.length() - meOnTheirs.cumAt : -1;
            if (Math.max(behind, ahead) < TOGETHER) {
                g.method = "together";
                g.meters = Geo.dist(me.headLat, me.headLon, other.headLat, other.headLon);
                g.seconds = 0;
            } else if (ahead >= behind) {
                g.method = "trail";
                g.dir = AHEAD;
                g.meters = ahead;
                g.seconds = Math.max(0, (me.headT - meOnTheirs.timeAt) / 1000);
            } else {
                g.method = "trail";
                g.dir = BEHIND;
                g.meters = behind;
                g.seconds = Math.max(0, (other.headT - oOnMine.timeAt) / 1000);
            }
            return g;
        }

        if (route != null && route.n > 1) {
            Trail.Match rm = route.matchNearest(me.headLat, me.headLon, ROUTE_TH);
            Trail.Match ro = route.matchNearest(other.headLat, other.headLon, ROUTE_TH);
            if (rm != null && ro != null) {
                double diff = ro.cumAt - rm.cumAt;
                g.approx = true;
                g.meters = Math.abs(diff);
                if (g.meters < TOGETHER) {
                    g.method = "together";
                    g.seconds = 0;
                    return g;
                }
                g.method = "route";
                g.dir = diff > 0 ? AHEAD : BEHIND;
                Trail leader = diff > 0 ? other : me;
                double v = leader.recentSpeed(10 * 60_000);
                if (v < 4) v = 12.5; // assume ~45 km/h when unknown
                g.seconds = (long) (g.meters / v);
                return g;
            }
        }

        g.method = "direct";
        g.meters = Geo.dist(me.headLat, me.headLon, other.headLat, other.headLon);
        return g;
    }
}
