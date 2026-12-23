package com.groupride.app;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.Assume;
import org.junit.Test;

/**
 * Removes a rider's saved (retained) messages from every relay:
 *   ./gradlew testDebugUnitTest --tests '*ClearRiderTest*' -Dclear=CODE:RIDER_ID
 */
public class ClearRiderTest {
    @Test
    public void clear() throws Exception {
        String arg = System.getProperty("clear", "false");
        Assume.assumeTrue(arg.contains(":"));
        String code = arg.substring(0, arg.indexOf(':')), id = arg.substring(arg.indexOf(':') + 1);
        String base = "grpride/v1/" + new Crypto(code).room + "/";
        for (MultiLink.Server s : MultiLink.serversFor(Prefs.DEFAULT_BROKER)) {
            for (String u : s.uris) {
                try {
                    MqttConnectOptions o = new MqttConnectOptions();
                    o.setCleanSession(true);
                    o.setConnectionTimeout(10);
                    if (s.user != null) { o.setUserName(s.user); o.setPassword(s.pass.toCharArray()); }
                    MqttClient cl = new MqttClient(u, "gr-clear-" + Long.toHexString(System.nanoTime()), new MemoryPersistence());
                    cl.connect(o);
                    for (String k : new String[]{"p/", "t/", "m/"}) cl.publish(base + k + id, new byte[0], 1, true);
                    cl.disconnect();
                    System.out.println("CLEARED on " + s.name);
                    break;
                } catch (Exception e) {
                    System.out.println("cannot use " + u + ": " + e);
                }
            }
        }
    }
}
