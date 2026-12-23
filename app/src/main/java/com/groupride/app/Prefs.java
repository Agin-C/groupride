package com.groupride.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

final class Prefs {
    static final String DEFAULT_BROKER = "ssl://broker.hivemq.com:8883";
    /** Hosted read-only web viewer (GitHub Pages). The watch code goes after #, never sent to the host. */
    static final String VIEWER_URL = "https://sonu-simon.github.io/groupride/";

    private Prefs() {}

    static SharedPreferences get(Context c) {
        return c.getApplicationContext().getSharedPreferences("groupride", Context.MODE_PRIVATE);
    }

    static String riderId(Context c) {
        SharedPreferences p = get(c);
        String id = p.getString("id", null);
        if (id == null) {
            id = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            p.edit().putString("id", id).apply();
        }
        return id;
    }

    static double gapAlertKm(Context c) {
        try {
            return Double.parseDouble(get(c).getString("gapKm", "5"));
        } catch (Exception e) {
            return 5;
        }
    }
}
