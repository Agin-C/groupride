package com.groupride.app;

import android.os.Handler;
import android.util.Log;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Connects to several independent public relay servers at once and sends everything through
 * every one that is reachable. If a rider's network blocks one server (DNS filtering, blocked
 * ports...), they still meet the group on another. Duplicate messages are harmless: positions
 * carry timestamps, tracks merge idempotently, the destination is versioned.
 */
final class MultiLink {
    private static final String TAG = "GroupRide";

    static final class Server {
        final String name, user, pass;
        final String[] uris;
        Server(String name, String[] uris, String user, String pass) { this.name = name; this.uris = uris; this.user = user; this.pass = pass; }
    }

    private final RideLink.Listener up;
    private final List<RideLink> links = new ArrayList<>();
    private final List<Server> servers;
    private final boolean[] connected;
    private final String[] detail;
    private final Crypto crypto;
    private final Crypto watch;          // read-only mirror for family viewers (may be null)
    private final String mainBase, watchBase;
    private final Map<String, byte[]> retained = new LinkedHashMap<>(); // full topic -> payload

    /** The default trio, or just the one the user typed if it's something else. */
    static List<Server> serversFor(String broker) {
        List<Server> list = new ArrayList<>();
        String b = broker == null ? "" : broker.trim();
        boolean known = b.isEmpty() || b.contains("broker.hivemq.com") || b.contains("broker.emqx.io")
                || b.contains("public.cloud.shiftr.io");
        if (!known) {
            list.add(new Server("custom", new String[]{b}, null, null));
            return list;
        }
        list.add(new Server("HiveMQ", RideLink.serverUris(b.contains("broker.hivemq.com") ? b : "ssl://broker.hivemq.com:8883"), null, null));
        list.add(new Server("EMQX", RideLink.serverUris(b.contains("broker.emqx.io") ? b : "ssl://broker.emqx.io:8883"), null, null));
        list.add(new Server("shiftr", new String[]{"wss://public.cloud.shiftr.io:443", "ssl://public.cloud.shiftr.io:8883",
                "tcp://public.cloud.shiftr.io:1883"}, "public", "public"));
        return list;
    }

    MultiLink(String broker, Crypto crypto, String clientIdBase, Handler main, RideLink.Listener up) throws Exception {
        this(broker, crypto, null, clientIdBase, main, up);
    }

    MultiLink(String broker, Crypto crypto, Crypto watch, String clientIdBase, Handler main, RideLink.Listener up) throws Exception {
        this.up = up;
        this.crypto = crypto;
        this.watch = watch;
        this.mainBase = "grpride/v1/" + crypto.room + "/";
        this.watchBase = watch == null ? null : "grpride/v1/" + watch.room + "/";
        this.servers = serversFor(broker);
        connected = new boolean[servers.size()];
        detail = new String[servers.size()];
        for (int i = 0; i < servers.size(); i++) {
            Server s = servers.get(i);
            final int idx = i;
            detail[i] = "connecting";
            links.add(new RideLink(s.uris, s.user, s.pass, crypto, clientIdBase + "-" + i, main, new RideLink.Listener() {
                @Override public void onLinkMessage(String kind, String riderId, JSONObject o) {
                    MultiLink.this.up.onLinkMessage(kind, riderId, o);
                }

                @Override public void onLinkStatus(boolean c, String d) {
                    boolean newly = c && !connected[idx];
                    connected[idx] = c;
                    detail[idx] = d;
                    if (newly) replayRetained(links.get(idx));
                    report();
                }
            }));
        }
    }

    void connect() {
        for (RideLink l : links) l.connect();
    }

    boolean isConnected() {
        for (RideLink l : links) if (l.isConnected()) return true;
        return false;
    }

    void publish(String sub, JSONObject o, boolean keep) {
        send(mainBase + sub, crypto, o, keep);
        if (watch != null) send(watchBase + sub, watch, o, keep);
    }

    private void send(String topic, Crypto c, JSONObject o, boolean keep) {
        byte[] p;
        try {
            p = c.encrypt(o.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(TAG, "encrypt", e);
            return;
        }
        if (keep) retained.put(topic, p);
        for (RideLink l : links) l.publishTopic(topic, p, keep);
    }

    private void replayRetained(RideLink l) {
        for (Map.Entry<String, byte[]> e : retained.entrySet()) l.publishTopic(e.getKey(), e.getValue(), true);
    }

    void close() {
        for (RideLink l : links) l.close();
    }

    private void report() {
        int n = 0;
        for (boolean c : connected) if (c) n++;
        String d;
        if (n > 0) {
            d = servers.size() == 1 ? detail[0] : "Connected (" + n + "/" + servers.size() + " servers)";
        } else {
            StringBuilder sb = new StringBuilder("No connection to servers");
            sb.append(" (");
            for (int i = 0; i < servers.size(); i++) {
                if (i > 0) sb.append("; ");
                String r = detail[i];
                int a = r.indexOf('('), z = r.lastIndexOf(')');
                sb.append(servers.get(i).name).append(": ").append(a >= 0 && z > a ? r.substring(a + 1, z) : r);
            }
            sb.append(") — retrying");
            d = sb.toString();
        }
        up.onLinkStatus(n > 0, d);
    }
}
