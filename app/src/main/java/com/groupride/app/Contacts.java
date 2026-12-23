package com.groupride.app;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Phone numbers for riders (linked from the phonebook) and favourite contacts (Home, Dad...).
 * Stored only on this phone — never sent to the servers.
 */
final class Contacts {
    static final class Entry {
        final String label, number;
        Entry(String label, String number) { this.label = label; this.number = number; }
    }

    private Contacts() {}

    private static JSONObject links(Context c) {
        try {
            return new JSONObject(Prefs.get(c).getString("riderLinks", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** Number linked to this rider (by id, falling back to the rider's name), or null. */
    static String riderNumber(Context c, String riderId, String riderName) {
        JSONObject l = links(c);
        JSONObject e = l.optJSONObject(riderId);
        if (e == null && riderName != null) e = l.optJSONObject("name:" + riderName.trim().toLowerCase(Locale.ROOT));
        return e == null ? null : e.optString("num", null);
    }

    static String riderContactName(Context c, String riderId, String riderName) {
        JSONObject l = links(c);
        JSONObject e = l.optJSONObject(riderId);
        if (e == null && riderName != null) e = l.optJSONObject("name:" + riderName.trim().toLowerCase(Locale.ROOT));
        return e == null ? null : e.optString("contact", null);
    }

    static void linkRider(Context c, String riderId, String riderName, String contactName, String number) {
        try {
            JSONObject l = links(c);
            JSONObject e = new JSONObject();
            e.put("contact", contactName);
            e.put("num", number);
            l.put(riderId, e);
            if (riderName != null) l.put("name:" + riderName.trim().toLowerCase(Locale.ROOT), e);
            Prefs.get(c).edit().putString("riderLinks", l.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static List<Entry> favourites(Context c) {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.get(c).getString("favourites", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Entry(o.getString("label"), o.getString("num")));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void saveFavourites(Context c, List<Entry> list) {
        try {
            JSONArray a = new JSONArray();
            for (Entry e : list) {
                JSONObject o = new JSONObject();
                o.put("label", e.label);
                o.put("num", e.number);
                a.put(o);
            }
            Prefs.get(c).edit().putString("favourites", a.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static void addFavourite(Context c, String label, String number) {
        List<Entry> l = favourites(c);
        l.add(new Entry(label, number));
        saveFavourites(c, l);
    }

    static void removeFavourite(Context c, int index) {
        List<Entry> l = favourites(c);
        if (index >= 0 && index < l.size()) l.remove(index);
        saveFavourites(c, l);
    }

    /** Reads {name, number} from a phone-number contact picked with ACTION_PICK. */
    static String[] readPicked(Context c, Uri uri) {
        if (uri == null) return null;
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return new String[]{cur.getString(0), cur.getString(1)};
        } catch (Exception ignored) {
        }
        return null;
    }

    static Intent pickIntent() {
        return new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
    }

    static boolean canCallDirectly(Context c) {
        return c.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
    }

    /** Calls straight away if allowed, otherwise opens the dialer with the number filled in. */
    static void call(Context c, String number) {
        if (number == null || number.isEmpty()) return;
        Intent i = new Intent(canCallDirectly(c) ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(c, "Couldn't start the call", Toast.LENGTH_SHORT).show();
        }
    }
}
