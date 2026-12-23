package com.groupride.app;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Real-phone check (not part of the normal run): waits for a phone running GroupRide with this
 * trip code to publish its position, then adds a moving "Test Rider" ~1.5 km away for a few minutes.
 *   ./gradlew testDebugUnitTest --tests '*PhoneCheckTest*' -Dphone=CODE
 */
public class PhoneCheckTest {
    @Test
    public void phone() throws Exception {
        String code = System.getProperty("phone", "false");
        Assume.assumeTrue(!"false".equals(code) && !code.isEmpty());
        Crypto c = new Crypto(code);
        String base = "grpride/v1/" + c.room + "/";
        MqttClient cl = new MqttClient(Prefs.DEFAULT_BROKER, "gr-check-" + Long.toHexString(System.nanoTime()), new MemoryPersistence());
        MqttConnectOptions o = new MqttConnectOptions();
        o.setCleanSession(true);
        cl.connect(o);

        CountDownLatch got = new CountDownLatch(1);
        AtomicReference<JSONObject> pos = new AtomicReference<>();
        cl.subscribe(base + "p/#", 0, (t, m) -> {
            if (t.endsWith("/test01") || m.getPayload().length == 0) return;
            JSONObject j = new JSONObject(new String(c.decrypt(m.getPayload()), StandardCharsets.UTF_8));
            if (System.currentTimeMillis() - j.getLong("t") > 120_000) return; // stale
            pos.set(j);
            got.countDown();
        });
        System.out.println("PHONE waiting for a rider on code " + code);
        if (!got.await(15, TimeUnit.MINUTES)) throw new AssertionError("no phone position received");
        JSONObject p = pos.get();
        System.out.println("PHONE OK rider=" + p.optString("n") + " fixAgeSec="
                + (System.currentTimeMillis() - p.getLong("t")) / 1000);

        double lat = p.getDouble("la") + 0.0135, lon = p.getDouble("lo") + 0.004; // ~1.5 km away
        long end = System.currentTimeMillis() + 4 * 60_000;
        int i = 0;
        while (System.currentTimeMillis() < end) {
            JSONObject t = new JSONObject();
            t.put("n", "Test Rider");
            t.put("la", lat + i * 0.00015); // drifts north ~17 m per step ≈ 15 km/h
            t.put("lo", lon);
            t.put("sp", 4.2);
            t.put("t", System.currentTimeMillis());
            cl.publish(base + "p/test01", c.encrypt(t.toString().getBytes(StandardCharsets.UTF_8)), 0, true);
            i++;
            Thread.sleep(4000);
        }
        cl.publish(base + "p/test01", new byte[0], 0, true); // clear the retained test rider
        cl.disconnect();
        System.out.println("PHONE test rider done");
    }
}
