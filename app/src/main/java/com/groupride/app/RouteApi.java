package com.groupride.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Free OpenStreetMap services: OSRM for the planned route, Nominatim for place search. */
final class RouteApi {
    private static final String UA = "GroupRide-Android/1.0";

    static final class Place {
        final String name, full;
        final double lat, lon;
        Place(String name, String full, double lat, double lon) { this.name = name; this.full = full; this.lat = lat; this.lon = lon; }
    }

    private RouteApi() {}

    /** Returns the encoded polyline of the driving route. */
    static String routeGeometry(double ola, double olo, double dla, double dlo) throws Exception {
        String u = String.format(Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.5f,%.5f;%.5f,%.5f?overview=full&geometries=polyline",
                olo, ola, dlo, dla);
        JSONObject j = new JSONObject(get(u));
        if (!"Ok".equals(j.optString("code"))) throw new IOException("Route not found (" + j.optString("code") + ")");
        return j.getJSONArray("routes").getJSONObject(0).getString("geometry");
    }

    static Trail trailFromGeometry(String geometry) {
        double[][] p = Polyline.decode(geometry);
        Trail t = new Trail();
        for (int i = 0; i < p[0].length; i++) t.appendPoint(p[0][i], p[1][i], 0, 0);
        return t;
    }

    static List<Place> search(String q) throws Exception {
        String u = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&countrycodes=in&accept-language=en&q="
                + URLEncoder.encode(q, "UTF-8");
        JSONArray a = new JSONArray(get(u));
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String full = o.optString("display_name", "?");
            String name = o.optString("name", "");
            if (name.isEmpty()) name = full.split(",")[0];
            out.add(new Place(name, full, o.getDouble("lat"), o.getDouble("lon")));
        }
        return out;
    }

    /** Short place name for a point (e.g. "Indian Oil, Krishnagiri"), or null. */
    static String reverse(double lat, double lon) throws Exception {
        String u = String.format(Locale.US,
                "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=17&accept-language=en&lat=%.6f&lon=%.6f", lat, lon);
        JSONObject o = new JSONObject(get(u));
        String name = o.optString("name", "");
        JSONObject ad = o.optJSONObject("address");
        String town = ad == null ? "" : ad.optString("village", ad.optString("town", ad.optString("city", ad.optString("county", ""))));
        if (name.isEmpty()) name = ad == null ? "" : ad.optString("road", "");
        if (name.isEmpty() && town.isEmpty()) return null;
        return name.isEmpty() ? town : (town.isEmpty() || name.equals(town) ? name : name + ", " + town);
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("User-Agent", UA);
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
                return bo.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            c.disconnect();
        }
    }
}
