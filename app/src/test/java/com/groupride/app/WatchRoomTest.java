package com.groupride.app;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Diagnostic: listens on every relay for a trip code and logs which riders show up where.
 *   ./gradlew testDebugUnitTest --tests '*WatchRoomTest*' -Dwatch=CODE -DwatchIgnore=RIDER_ID -DwatchLog=/path/file
 * Finishes once two other riders have been seen recently (or after 20 minutes).
 */
public class WatchRoomTest {
    @Test
    public void watch() throws Exception {
        String code = System.getProperty("watch", "false");
        Assume.assumeTrue(!"false".equals(code));
        String ignore = System.getProperty("watchIgnore", "");
        String logPath = System.getProperty("watchLog", "/dev/null");
        Crypto c = new Crypto(code);
        String base = "grpride/v1/" + c.room + "/";
        Map<String, Map<String, String>> seen = new ConcurrentHashMap<>(); // rider -> server -> info
        Map<String, String> names = new ConcurrentHashMap<>();
        for (MultiLink.Server s : MultiLink.serversFor(Prefs.DEFAULT_BROKER)) {
            for (String u : s.uris) {
                try {
                    MqttConnectOptions o = new MqttConnectOptions();
                    o.setCleanSession(true);
                    o.setAutomaticReconnect(true);
                    o.setConnectionTimeout(10);
                    if (s.user != null) { o.setUserName(s.user); o.setPassword(s.pass.toCharArray()); }
                    MqttClient cl = new MqttClient(u, "gr-watch-" + Long.toHexString(System.nanoTime()), new MemoryPersistence());
                    cl.connect(o);
                    cl.subscribe(base + "p/#", 0, (t, m) -> {
                        if (m.getPayload().length == 0) return;
                        String id = t.substring(t.lastIndexOf('/') + 1);
                        if (java.util.Arrays.asList(ignore.split(",")).contains(id) || id.startsWith("test")) return;
                        JSONObject j = new JSONObject(new String(c.decrypt(m.getPayload()), StandardCharsets.UTF_8));
                        long age = (System.currentTimeMillis() - j.getLong("t")) / 1000;
                        if (age > 600) return;
                        names.put(id, j.optString("n"));
                        seen.computeIfAbsent(id, k -> new TreeMap<>()).put(s.name, "fix " + age + "s old");
                    });
                    break; // one port per server is enough for watching
                } catch (Exception e) {
                    System.out.println("WATCH cannot use " + u + ": " + e);
                }
            }
        }
        long end = System.currentTimeMillis() + 20 * 60_000;
        while (System.currentTimeMillis() < end) {
            try (FileWriter w = new FileWriter(logPath)) {
                for (String id : seen.keySet()) w.write(names.get(id) + " (" + id + "): " + seen.get(id) + "\n");
            }
            if (seen.size() >= 2) { Thread.sleep(20_000); break; }
            Thread.sleep(5000);
        }
        try (FileWriter w = new FileWriter(logPath)) {
            for (String id : seen.keySet()) w.write(names.get(id) + " (" + id + "): " + seen.get(id) + "\n");
            w.write("DONE riders=" + seen.size() + "\n");
        }
    }
}
