package com.groupride.app;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class GapEngineTest {
    // A road heading roughly west from Chennai (lat 13.0, lon 80.2) with a gentle curve.
    static double[] roadPoint(double meters) {
        double lat = 13.0 + 0.00002 * Math.sin(meters / 3000.0) * 50;
        double lon = 80.2 - meters / 108_400.0; // ~1 deg lon = 108.4 km at 13°N
        return new double[]{lat, lon};
    }

    /** Simulates a rider moving along the road at a fixed speed, fixes every 4 s. */
    static void ride(Trail t, double startM, double speedMs, long t0, long t1) {
        for (long ts = t0; ts <= t1; ts += 4000) {
            double[] p = roadPoint(startM + speedMs * (ts - t0) / 1000.0);
            t.addFix(p[0], p[1], ts);
        }
    }

    @Test
    public void leaderAheadByThreeKm() {
        long T0 = 1_700_000_000_000L;
        Trail lead = new Trail(), me = new Trail();
        double v = 50 / 3.6;
        // Leader starts 3 km ahead at the same time... but trails must overlap, so leader starts at 0
        // and I start at 0 216 s later (= 3 km at 50 km/h).
        ride(lead, 0, v, T0, T0 + 3600_000);
        ride(me, 0, v, T0 + 216_000, T0 + 3600_000);

        GapEngine.Gap g = GapEngine.compute(me, lead, null);
        assertEquals("trail", g.method);
        assertEquals(GapEngine.AHEAD, g.dir);
        assertEquals(3000, g.meters, 60);
        assertEquals(216, g.seconds, 6);

        GapEngine.Gap back = GapEngine.compute(lead, me, null);
        assertEquals(GapEngine.BEHIND, back.dir);
        assertEquals(3000, back.meters, 60);
        assertEquals(216, back.seconds, 6);
    }

    @Test
    public void stoppedLeaderTimeGapGrowsDistanceShrinks() {
        long T0 = 1_700_000_000_000L;
        Trail lead = new Trail(), me = new Trail();
        double v = 50 / 3.6;
        ride(lead, 0, v, T0, T0 + 1800_000);                 // rides 25 km then stops
        double stopAt = v * 1800;
        for (long ts = T0 + 1800_000; ts <= T0 + 2400_000; ts += 4000) { // tea for 10 min
            double[] p = roadPoint(stopAt);
            lead.addFix(p[0] + 0.00003 * Math.sin(ts), p[1], ts); // GPS jitter ~3 m
        }
        ride(me, 0, v, T0 + 900_000, T0 + 2400_000);          // I started 15 min later → at 20.8 km now
        assertTrue("leader should be stopped", lead.stoppedSince() > 0);

        GapEngine.Gap g = GapEngine.compute(me, lead, null);
        assertEquals("trail", g.method);
        assertEquals(GapEngine.AHEAD, g.dir);
        assertEquals(stopAt - v * 1500, g.meters, 60);        // ~4.2 km
        // Leader was at my current spot (20.8 km) at T0+1500 s; my last fix is T0+2400 s → 900 s
        assertEquals(900, g.seconds, 8);
    }

    @Test
    public void overtakeWhileLeaderStopped() {
        long T0 = 1_700_000_000_000L;
        Trail a = new Trail(), me = new Trail();
        double v = 50 / 3.6;
        ride(a, 0, v, T0, T0 + 1800_000);
        double stopAt = v * 1800; // 25 km
        for (long ts = T0 + 1804_000; ts <= T0 + 2400_000; ts += 4000) {
            double[] p = roadPoint(stopAt);
            a.addFix(p[0], p[1], ts);
        }
        ride(me, 0, v, T0 + 300_000, T0 + 2400_000); // at the end I'm at 29.2 km
        GapEngine.Gap g = GapEngine.compute(me, a, null);
        assertEquals("trail", g.method);
        assertEquals(GapEngine.BEHIND, g.dir);
        assertEquals(29_166 - 25_000, g.meters, 80);
        // I passed A's spot at T0+300s + 1800s = T0+2100s; now (A's last fix) is T0+2400 → 300 s
        assertEquals(300, g.seconds, 8);
        assertTrue(a.stoppedSince() > 0);
    }

    @Test
    public void ridingTogether() {
        long T0 = 1_700_000_000_000L;
        Trail a = new Trail(), me = new Trail();
        double v = 50 / 3.6;
        ride(a, 30, v, T0, T0 + 600_000);
        ride(me, 0, v, T0, T0 + 600_000);
        GapEngine.Gap g = GapEngine.compute(me, a, null);
        assertEquals("together", g.method);
    }

    @Test
    public void routeFallbackWhenTrailsDontOverlap() {
        long T0 = 1_700_000_000_000L;
        Trail route = new Trail();
        for (int m = 0; m <= 100_000; m += 200) { double[] p = roadPoint(m); route.appendPoint(p[0], p[1], 0, 0); }
        Trail a = new Trail(), me = new Trail();
        double v = 50 / 3.6;
        ride(a, 40_000, v, T0, T0 + 600_000);   // joined late, no shared history
        ride(me, 20_000, v, T0, T0 + 600_000);
        GapEngine.Gap g = GapEngine.compute(me, a, route);
        assertEquals("route", g.method);
        assertTrue(g.approx);
        assertEquals(GapEngine.AHEAD, g.dir);
        assertEquals(20_000, g.meters, 300);
        assertEquals(20_000 / v, g.seconds, 120);

        GapEngine.Gap d = GapEngine.compute(me, a, null);
        assertEquals("direct", d.method);
    }

    @Test
    public void trackBackfillAfterSignalLoss() throws Exception {
        long T0 = 1_700_000_000_000L;
        double v = 50 / 3.6;
        Trail leaderOwn = new Trail();
        ride(leaderOwn, 0, v, T0, T0 + 1800_000);
        // What I received live: only the first 10 minutes and the last fix (dead zone in between)
        Trail leaderSeen = new Trail();
        ride(leaderSeen, 0, v, T0, T0 + 600_000);
        double[] last = roadPoint(v * 1800);
        leaderSeen.addFix(last[0], last[1], T0 + 1800_000);

        JSONObject trk = TrackCodec.encode(leaderOwn, T0 + 1800_000);
        TrackCodec.mergeInto(leaderSeen, trk);

        Trail me = new Trail();
        ride(me, 0, v, T0 + 120_000, T0 + 1800_000);
        GapEngine.Gap g = GapEngine.compute(me, leaderSeen, null);
        assertEquals("trail", g.method);
        assertEquals(GapEngine.AHEAD, g.dir);
        assertEquals(v * 120, g.meters, 60);
        assertEquals(120, g.seconds, 6);
        assertEquals(leaderOwn.length(), leaderSeen.length(), 50);
    }

    @Test
    public void polylineRoundTrip() {
        double[] la = {13.08268, 13.0, 12.97159}, lo = {80.27072, 79.5, 77.59456};
        String s = Polyline.encode(la, lo, 0, 3);
        double[][] d = Polyline.decode(s);
        assertEquals(3, d[0].length);
        for (int i = 0; i < 3; i++) {
            assertEquals(la[i], d[0][i], 1e-5);
            assertEquals(lo[i], d[1][i], 1e-5);
        }
    }

    @Test
    public void cryptoRoundTripAndWrongCode() throws Exception {
        Crypto a = new Crypto("abcd-2345"), b = new Crypto("ABCD2345"), c = new Crypto("ZZZZ2345");
        assertEquals(a.room, b.room);
        assertNotEquals(a.room, c.room);
        byte[] enc = a.encrypt("hello".getBytes(StandardCharsets.UTF_8));
        assertEquals("hello", new String(b.decrypt(enc), StandardCharsets.UTF_8));
        try {
            c.decrypt(enc);
            fail("wrong code must not decrypt");
        } catch (Exception expected) {
        }
        assertEquals(8, Crypto.newCode().length());
    }

    @Test
    public void formatting() {
        assertEquals("650 m", Fmt.dist(648));
        assertEquals("3.2 km", Fmt.dist(3240));
        assertEquals("212 km", Fmt.dist(212_300));
        assertEquals("4 min", Fmt.dur(236));
        assertEquals("1 h 05", Fmt.dur(3900));
    }

    /** Real end-to-end check against the public broker: ./gradlew test -Dlive=true */
    @Test
    public void liveBrokerRoundTrip() throws Exception {
        Assume.assumeTrue(Boolean.getBoolean("live"));
        LiveBrokerCheck.run(Prefs.DEFAULT_BROKER);
        LiveBrokerCheck.runAllPorts(Prefs.DEFAULT_BROKER);
    }
}
