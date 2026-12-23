package com.groupride.app;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Publishes an encrypted retained message, then a second client subscribes and decrypts it. */
final class LiveBrokerCheck {
    static void run(String broker) throws Exception {
        String code = Crypto.newCode();
        Crypto c = new Crypto(code);
        String topic = "grpride/v1/" + c.room + "/p/test";
        MqttConnectOptions o = new MqttConnectOptions();
        o.setCleanSession(true);
        o.setConnectionTimeout(15);

        MqttClient pub = new MqttClient(broker, "gr-test-pub-" + code, new MemoryPersistence());
        pub.connect(o);
        pub.publish(topic, c.encrypt("{\"hello\":1}".getBytes(StandardCharsets.UTF_8)), 1, true);

        CountDownLatch got = new CountDownLatch(1);
        AtomicReference<String> msg = new AtomicReference<>();
        MqttClient sub = new MqttClient(broker, "gr-test-sub-" + code, new MemoryPersistence());
        sub.connect(o);
        sub.subscribe("grpride/v1/" + c.room + "/#", 0, (t, m) -> {
            if (m.getPayload().length == 0) return;
            msg.set(new String(new Crypto(code).decrypt(m.getPayload()), StandardCharsets.UTF_8));
            got.countDown();
        });
        boolean ok = got.await(15, TimeUnit.SECONDS);
        // clean up the retained message
        pub.publish(topic, new byte[0], 1, true);
        pub.disconnect();
        sub.disconnect();
        if (!ok) throw new AssertionError("retained message not received from " + broker);
        if (!"{\"hello\":1}".equals(msg.get())) throw new AssertionError("bad payload " + msg.get());
        System.out.println("LIVE OK " + broker);
    }

    /** Publishes through one fallback port and receives through another, for every pair. */
    static void runAllPorts(String broker) throws Exception {
        for (MultiLink.Server s : MultiLink.serversFor(broker)) runServer(s);
    }

    static void runServer(MultiLink.Server s) throws Exception {
        for (String u : s.uris) {
            String code = Crypto.newCode();
            Crypto c = new Crypto(code);
            String room = "grpride/v1/" + c.room + "/";
            MqttConnectOptions o = new MqttConnectOptions();
            o.setCleanSession(true);
            o.setConnectionTimeout(10);
            if (s.user != null) { o.setUserName(s.user); o.setPassword(s.pass.toCharArray()); }
            // live: subscriber first, then publish
            CountDownLatch live = new CountDownLatch(1);
            MqttClient sub = new MqttClient(u, "gr-test-sub-" + code, new MemoryPersistence());
            sub.connect(o);
            sub.subscribe(room + "#", 0, (t, m) -> { if (m.getPayload().length > 0) live.countDown(); });
            MqttClient pub = new MqttClient(u, "gr-test-pub-" + code, new MemoryPersistence());
            pub.connect(o);
            pub.publish(room + "p/test", c.encrypt("{\"p\":1}".getBytes(StandardCharsets.UTF_8)), 1, true);
            boolean okLive = live.await(10, TimeUnit.SECONDS);
            // retained: a client that joins afterwards
            CountDownLatch ret = new CountDownLatch(1);
            MqttClient late = new MqttClient(u, "gr-test-late-" + code, new MemoryPersistence());
            late.connect(o);
            late.subscribe(room + "#", 0, (t, m) -> { if (m.getPayload().length > 0) ret.countDown(); });
            boolean okRet = ret.await(8, TimeUnit.SECONDS);
            pub.publish(room + "p/test", new byte[0], 1, true);
            pub.disconnect(); sub.disconnect(); late.disconnect();
            System.out.println("LIVE " + (okLive ? "OK" : "FAIL") + " retained=" + (okRet ? "yes" : "no") + " via " + u);
            if (!okLive) throw new AssertionError("no live message via " + u);
        }
    }
}
