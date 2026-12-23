package com.groupride.app;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

/**
 * Emulator test helper (not part of the normal test run): simulates two riders on the same road
 * the emulator is being moved along. Run with:
 *   ./gradlew testDebugUnitTest --tests '*FakeRidersTest*' -Dfake=CODE -DfakeStart=EPOCH_MS -DfakeSecs=180
 * Arun started 300 s before me (≈4.2 km ahead), Priya starts 120 s after me (≈1.7 km behind)
 * and stops for tea after 150 s.
 */
public class FakeRidersTest {
    static final double V = 50 / 3.6;

    @Test
    public void simulate() throws Exception {
        String code = System.getProperty("fake", "");
        Assume.assumeTrue(!code.isEmpty() && !"false".equals(code));
        long start = Long.parseLong(System.getProperty("fakeStart"));
        long secs = Long.parseLong(System.getProperty("fakeSecs", "180"));
        Crypto c = new Crypto(code);
        String base = "grpride/v1/" + c.room + "/";
        watchC = Crypto.forWatch(Crypto.watchCode(code));
        watchBase = "grpride/v1/" + watchC.room + "/";
        mainBase = base;
        MqttClient cl = new MqttClient(Prefs.DEFAULT_BROKER, "gr-fake-" + code, new MemoryPersistence());
        MqttConnectOptions o = new MqttConnectOptions();
        o.setCleanSession(true);
        cl.connect(o);

        Trail arun = new Trail(), priya = new Trail();
        long arunStart = start - 300_000, priyaStart = start + 120_000;
        // Arun's history before "now" (as if he'd been sharing all along)
        long now = System.currentTimeMillis();
        for (long t = arunStart; t <= now; t += 4000) step(arun, arunStart, t, -1);
        JSONObject trk = TrackCodec.encode(arun, now);
        trk.put("n", "Arun");
        pub(cl, c, base + "t/arun01", trk);

        long end = now + secs * 1000;
        boolean sentMsg = false, sentRegroup = false;
        while (System.currentTimeMillis() < end) {
            long t = System.currentTimeMillis();
            if (!sentMsg && t - now > 45_000) {
                JSONObject m = new JSONObject();
                m.put("n", "Priya");
                m.put("k", "tea");
                m.put("x", "Tea break");
                m.put("t", t);
                pub(cl, c, base + "m/priya01", m);
                sentMsg = true;
            }
            if (!sentRegroup && t - now > 90_000) {
                double[] p = GapEngineTest.roadPoint(V * (t - start) / 1000.0 + 8000); // 8 km ahead of me
                JSONObject g = new JSONObject();
                g.put("name", "Test dhaba");
                g.put("la", p[0]);
                g.put("lo", p[1]);
                g.put("by", "Arun");
                g.put("t", t);
                g.put("on", true);
                pub(cl, c, base + "g", g);
                sentRegroup = true;
            }
            step(arun, arunStart, t, -1);
            step(priya, priyaStart, t, 150_000);
            JSONObject pa = pos("Arun", arun); pa.put("b", 64);
            JSONObject pp = pos("Priya", priya); pp.put("b", 14);
            pub(cl, c, base + "p/arun01", pa);
            pub(cl, c, base + "p/priya01", pp);
            Thread.sleep(4000);
        }
        cl.disconnect();
    }

    /** Moves a rider along the road; stopAfter ms after their start they stop (or -1 never). */
    static void step(Trail tr, long riderStart, long t, long stopAfter) {
        long moving = Math.max(0, t - riderStart);
        if (stopAfter > 0) moving = Math.min(moving, stopAfter);
        double[] p = GapEngineTest.roadPoint(V * moving / 1000.0);
        tr.addFix(p[0], p[1], t);
    }

    static JSONObject pos(String name, Trail tr) throws Exception {
        JSONObject o = new JSONObject();
        o.put("n", name);
        o.put("la", tr.headLat);
        o.put("lo", tr.headLon);
        o.put("sp", tr.stoppedSince() > 0 ? 0 : V);
        o.put("t", tr.headT);
        return o;
    }

    static Crypto watchC;
    static String watchBase, mainBase;

    /** Publishes to the riders' channel and mirrors to the read-only watch channel, like the app. */
    static void pub(MqttClient cl, Crypto c, String topic, JSONObject o) throws Exception {
        cl.publish(topic, c.encrypt(o.toString().getBytes(StandardCharsets.UTF_8)), 0, true);
        if (watchC != null && topic.startsWith(mainBase)) {
            cl.publish(watchBase + topic.substring(mainBase.length()), watchC.encrypt(o.toString().getBytes(StandardCharsets.UTF_8)), 0, true);
        }
    }
}
