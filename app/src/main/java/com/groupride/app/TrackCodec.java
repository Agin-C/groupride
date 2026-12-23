package com.groupride.app;

import org.json.JSONArray;
import org.json.JSONObject;

/** Packs the last part of a trail into a compact JSON message (polyline + second offsets). */
final class TrackCodec {
    static final long WINDOW_MS = 60 * 60_000L;
    static final int MAX_POINTS = 1500;

    private TrackCodec() {}

    static JSONObject encode(Trail tr, long now) throws Exception {
        if (tr.n == 0) return null;
        int k = tr.indexSince(now - WINDOW_MS);
        if (tr.n - k > MAX_POINTS) k = tr.n - MAX_POINTS;
        long t0 = tr.tArr[k];
        JSONArray a = new JSONArray(), w = new JSONArray();
        for (int i = k; i < tr.n; i++) {
            a.put((tr.tArr[i] - t0) / 1000);
            w.put(Math.max(0, (tr.tDep[i] - tr.tArr[i]) / 1000));
        }
        JSONObject o = new JSONObject();
        o.put("t0", t0);
        o.put("p", Polyline.encode(tr.lat, tr.lon, k, tr.n));
        o.put("a", a);
        o.put("w", w);
        return o;
    }

    static void mergeInto(Trail tr, JSONObject o) throws Exception {
        double[][] p = Polyline.decode(o.getString("p"));
        JSONArray a = o.getJSONArray("a"), w = o.getJSONArray("w");
        long t0 = o.getLong("t0");
        int m = Math.min(p[0].length, Math.min(a.length(), w.length()));
        long[] ta = new long[m], td = new long[m];
        for (int i = 0; i < m; i++) {
            ta[i] = t0 + a.getLong(i) * 1000;
            td[i] = ta[i] + w.getLong(i) * 1000;
        }
        tr.merge(p[0], p[1], ta, td, m);
    }
}
