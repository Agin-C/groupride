package com.groupride.app;

import android.os.Handler;
import android.util.Log;

import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

/**
 * Connection to the MQTT relay. Topics (all payloads AES-GCM encrypted with the trip code):
 *   grpride/v1/ROOM/p/RIDER   latest position (retained)
 *   grpride/v1/ROOM/t/RIDER   last ~60 min of trail, for gap backfill (retained)
 *   grpride/v1/ROOM/d         destination (retained)
 * All callbacks to the listener are delivered on the main thread.
 */
final class RideLink implements MqttCallbackExtended {
    private static final String TAG = "GroupRide";

    interface Listener {
        void onLinkMessage(String kind, String riderId, JSONObject o);
        void onLinkStatus(boolean connected, String detail);
    }

    private final String base;
    private final Crypto crypto;
    private final Handler main;
    private final Listener listener;
    private final MqttAsyncClient client;
    private volatile boolean closed;
    private int retryMs = 3000;
    private final String[] uris;
    private final String user, pass;

    RideLink(String broker, Crypto crypto, String clientId, Handler main, Listener l) throws Exception {
        this(serverUris(broker), null, null, crypto, clientId, main, l);
    }

    RideLink(String[] uris, String user, String pass, Crypto crypto, String clientId, Handler main, Listener l) throws Exception {
        this.base = "grpride/v1/" + crypto.room + "/";
        this.crypto = crypto;
        this.main = main;
        this.listener = l;
        this.uris = uris;
        this.user = user;
        this.pass = pass;
        client = new MqttAsyncClient(uris[0], clientId, new MemoryPersistence());
        client.setCallback(this);
    }

    /** Publishes an already-encrypted payload to a full topic (e.g. the family watch channel). */
    void publishTopic(String topic, byte[] payload, boolean retained) {
        if (closed || !isConnected()) return;
        try {
            client.publish(topic, payload, 0, retained);
        } catch (Exception e) {
            Log.w(TAG, "publish failed", e);
        }
    }

    /** Publishes an already-encrypted payload (used to replay retained state to a server that just connected). */
    void publishRaw(String sub, byte[] payload, boolean retained) {
        if (closed || !isConnected()) return;
        try {
            client.publish(base + sub, payload, 0, retained);
        } catch (Exception e) {
            Log.w(TAG, "publish failed", e);
        }
    }

    /**
     * Same server reached through several ports, tried in order. Mobile networks often block the
     * usual MQTT port 8883; the WebSocket ports look like ordinary web traffic. Payloads are
     * encrypted with the trip code either way, so the plain-TCP fallback is still private.
     */
    static String[] serverUris(String broker) {
        String b = broker.trim();
        String host = b.replaceFirst("^[a-z]+://", "").replaceFirst("[:/].*$", "");
        String[] list;
        if (host.equals("broker.hivemq.com")) {
            list = new String[]{"ssl://broker.hivemq.com:8883", "wss://broker.hivemq.com:8884/mqtt",
                    "ws://broker.hivemq.com:8000/mqtt", "tcp://broker.hivemq.com:1883"};
        } else if (host.equals("broker.emqx.io")) {
            list = new String[]{"ssl://broker.emqx.io:8883", "wss://broker.emqx.io:8084/mqtt",
                    "ws://broker.emqx.io:8083/mqtt", "tcp://broker.emqx.io:1883"};
        } else {
            return new String[]{b};
        }
        // If the user typed one of the alternatives explicitly, try it first.
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String u : list) if (u.equalsIgnoreCase(b)) out.add(u);
        for (String u : list) if (!out.contains(u)) out.add(u);
        return out.toArray(new String[0]);
    }

    static String reason(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.net.UnknownHostException) return "no internet / DNS";
            if (t instanceof java.net.SocketTimeoutException) return "timed out";
            if (t instanceof javax.net.ssl.SSLException) return "secure connection failed";
            if (t instanceof java.net.ConnectException) return "connection refused";
            if (t.getCause() == null) return t.getClass().getSimpleName();
        }
        return "unknown";
    }

    void connect() {
        if (closed) return;
        MqttConnectOptions o = new MqttConnectOptions();
        o.setServerURIs(uris);
        if (user != null) {
            o.setUserName(user);
            o.setPassword(pass.toCharArray());
        }
        o.setAutomaticReconnect(true);
        o.setCleanSession(true);
        o.setKeepAliveInterval(30);
        o.setConnectionTimeout(8);
        o.setMaxInflight(64);
        o.setMaxReconnectDelay(15000);
        try {
            client.connect(o, null, new IMqttActionListener() {
                @Override public void onSuccess(IMqttToken t) { retryMs = 3000; }
                @Override public void onFailure(IMqttToken t, Throwable e) {
                    Log.w(TAG, "connect failed", e);
                    status(false, "No connection to server (" + reason(e) + ") — retrying");
                    scheduleRetry();
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "connect threw", e);
            status(false, "No connection to server (" + reason(e) + ") — retrying");
            scheduleRetry();
        }
    }

    private void scheduleRetry() {
        if (closed) return;
        main.postDelayed(this::connect, retryMs);
        retryMs = Math.min(retryMs * 2, 30000);
    }

    boolean isConnected() {
        try { return client.isConnected(); } catch (Exception e) { return false; }
    }

    void publish(String sub, JSONObject o, boolean retained) {
        if (closed || !isConnected()) return;
        try {
            byte[] p = crypto.encrypt(o.toString().getBytes(StandardCharsets.UTF_8));
            client.publish(base + sub, p, 0, retained);
        } catch (Exception e) {
            Log.w(TAG, "publish failed", e);
        }
    }

    void close() {
        closed = true;
        new Thread(() -> {
            try {
                if (client.isConnected()) client.disconnect(1500).waitForCompletion(3000);
            } catch (Exception ignored) {
            }
            try { client.close(true); } catch (Exception ignored) {}
        }, "mqtt-close").start();
    }

    private void status(boolean c, String d) {
        main.post(() -> { if (!closed) listener.onLinkStatus(c, d); });
    }

    // ---- MqttCallbackExtended (called on Paho threads) ----

    @Override
    public void connectComplete(boolean reconnect, String serverURI) {
        try {
            client.subscribe(base + "#", 0);
        } catch (Exception e) {
            Log.w(TAG, "subscribe failed", e);
        }
        status(true, "Connected (port " + serverURI.replaceAll(".*:([0-9]+).*", "$1") + ")");
    }

    @Override
    public void connectionLost(Throwable cause) {
        status(false, "Connection lost — reconnecting");
    }

    @Override
    public void messageArrived(String topic, MqttMessage msg) {
        try {
            if (!topic.startsWith(base)) return;
            String rest = topic.substring(base.length());
            String kind, id;
            int slash = rest.indexOf('/');
            if (slash < 0) { kind = rest; id = ""; } else { kind = rest.substring(0, slash); id = rest.substring(slash + 1); }
            byte[] payload = msg.getPayload();
            if (payload == null || payload.length == 0) { // retained message cleared: rider removed
                main.post(() -> { if (!closed) listener.onLinkMessage(kind, id, null); });
                return;
            }
            JSONObject o = new JSONObject(new String(crypto.decrypt(payload), StandardCharsets.UTF_8));
            main.post(() -> { if (!closed) listener.onLinkMessage(kind, id, o); });
        } catch (Throwable e) {
            // Never throw from here: Paho would drop the connection.
            Log.w(TAG, "bad message on " + topic + ": " + e);
        }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {}
}
