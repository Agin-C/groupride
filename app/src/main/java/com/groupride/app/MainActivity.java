package com.groupride.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Setup screen: name, trip code, permissions, destination, start/stop. */
public class MainActivity extends Activity implements RideService.UiListener {
    private static final int REQ_LOC = 1, REQ_NOTIF = 2, REQ_CALL = 3, REQ_PICK_RIDER = 10, REQ_PICK_FAV = 11;
    private LinearLayout riderRowsBox, favBox;
    private final java.util.ArrayList<TextView> riderRows = new java.util.ArrayList<>();
    private TextView riderHint, msgLogTv;
    private String pendingRiderId, pendingRiderName, pendingCall;
    private TextView regroupTv;
    private Button regroupGo, regroupClear;
    private LinearLayout colRoot, setupCard;
    private TextView setupSummary;
    private Button setupToggle;
    private boolean setupExpanded;
    private int permsMissing;
    private static final int BG = Ui.BG, CARD = Ui.CARD, ACCENT = Ui.PRIMARY;

    private SharedPreferences p;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private EditText nameEt, codeEt, destEt, kmEt, brokerEt;
    private CheckBox voiceCb;
    private Button startBtn, newCodeBtn;
    private TextView statusTv, ridersTv;
    private LinearLayout permBox, resultsBox;
    private RidersMap map;
    private float dens;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Prefs.get(this);
        dens = getResources().getDisplayMetrics().density;
        if (p.getString("code", "").isEmpty()) p.edit().putString("code", Crypto.newCode()).apply();
        buildUi();
        refreshFavourites();
        handleLinkIntent(getIntent());
    }

    private int dp(float v) { return Math.round(v * dens); }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private EditText edit(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF6B7680);
        return e;
    }

    /** Secondary button: >=48dp, muted fill, ripple. */
    private Button button(String s, View.OnClickListener l) {
        Button btn = new Button(this);
        btn.setText(s);
        btn.setAllCaps(false);
        btn.setTextColor(Ui.FG);
        btn.setTextSize(15);
        btn.setMinHeight(dp(48));
        btn.setMinimumHeight(dp(48));
        btn.setStateListAnimator(null);
        btn.setBackground(Ui.pressable(this, Ui.MUTED, 10));
        btn.setPadding(dp(14), dp(8), dp(14), dp(8));
        btn.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        btn.setLayoutParams(lp);
        return btn;
    }

    private LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.rounded(CARD, dp(16), Ui.BORDER, dp(1)));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        parent.addView(c, lp);
        if (title != null) {
            TextView t = text(title, 17, Ui.FG, true);
            t.setPadding(0, 0, 0, dp(6));
            c.addView(t);
        }
        return c;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private LinearLayout.LayoutParams fullWidth() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(dp(4), dp(6), dp(4), dp(2));
        return p;
    }

    private LinearLayout.LayoutParams halfWidth() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        return p;
    }

    private static LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    }

    private void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(20), dp(16), dp(32));
        sv.addView(col);

        colRoot = col;
        col.addView(text("GroupRide", 28, Ui.FG, true));
        col.addView(text("Live gaps between riders, messages, calls and music — floating over Google Maps.", 14, Ui.FG_MUTED, false));

        // --- Ride card ---
        LinearLayout ride = card(col, null);
        ride.addView(text("Your name", 13, Ui.FG_MUTED, false));
        nameEt = edit("Name the others will see", p.getString("name", ""), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        ride.addView(nameEt);
        TextView cl = text("Trip code — everyone in the group must enter the same code", 13, Ui.FG_MUTED, false);
        cl.setPadding(0, dp(8), 0, 0);
        ride.addView(cl);
        LinearLayout codeRow = row();
        codeEt = edit("8-letter code", p.getString("code", ""), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        codeEt.setTypeface(Typeface.MONOSPACE);
        codeEt.setTextSize(20);
        codeRow.addView(codeEt, weight());
        newCodeBtn = button("New", v -> codeEt.setText(Crypto.newCode()));
        codeRow.addView(newCodeBtn);
        codeRow.addView(button("Share", v -> shareCode()));
        ride.addView(codeRow);

        startBtn = button("Start ride", v -> toggleRide());
        startBtn.setTextSize(18);
        startBtn.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(60));
        sl.topMargin = dp(10);
        ride.addView(startBtn, sl);
        Button fam = button("Share live link (view only)", v -> shareWatch());
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        fl.topMargin = dp(8);
        fam.setCompoundDrawables(Ui.icon(this, R.drawable.ic_map, Ui.FG, 20), null, null, null);
        fam.setCompoundDrawablePadding(dp(8));
        ride.addView(fam, fl);
        statusTv = text("", 13, 0xFFB8C2CC, false);
        statusTv.setPadding(0, dp(8), 0, 0);
        ride.addView(statusTv);

        // --- Riders ---
        LinearLayout rc = card(col, "Riders");
        ridersTv = text("Start the ride to see the others.", 15, Color.WHITE, false);
        ridersTv.setPadding(0, dp(6), 0, 0);
        rc.addView(ridersTv);
        riderRowsBox = new LinearLayout(this);
        riderRowsBox.setOrientation(LinearLayout.VERTICAL);
        rc.addView(riderRowsBox);
        riderHint = text("Tap a rider to call, link a contact, navigate to them, or remove.", 12, 0xFF6B7680, false);
        riderHint.setVisibility(View.GONE);
        rc.addView(riderHint);
        map = new RidersMap(this);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(300));
        ml.topMargin = dp(10);
        rc.addView(map.view, ml);
        map.view.setVisibility(View.GONE);

        // --- Quick messages ---
        LinearLayout qc = card(col, "Quick message to the group");
        qc.addView(text("Everyone hears it and sees it on their panel. Also on the floating panel's Message button.", 13, Ui.FG_MUTED, false));
        android.widget.GridLayout qg = new android.widget.GridLayout(this);
        qg.setColumnCount(2);
        qg.setPadding(0, dp(6), 0, 0);
        for (RideService.Quick q : RideService.QUICK) {
            TextView b = Ui.button(this, q.label, q.icon, Ui.MUTED, Ui.FG, 15);
            b.setOnClickListener(v -> {
                RideService s = RideService.instance;
                if (s == null || !RideService.running()) { toast("Start the ride first"); return; }
                s.sendQuickMessage(q.key, q.label);
                toast("Sent to the group: " + q.label);
            });
            android.widget.GridLayout.LayoutParams gp = new android.widget.GridLayout.LayoutParams(
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED),
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f));
            gp.width = 0;
            gp.setMargins(dp(4), dp(4), dp(4), dp(4));
            qg.addView(b, gp);
        }
        qc.addView(qg);
        msgLogTv = text("", 13, 0xFFB8C2CC, false);
        msgLogTv.setPadding(0, dp(6), 0, 0);
        qc.addView(msgLogTv);

        // --- Regroup ---
        LinearLayout gc = card(col, "Regroup point");
        regroupTv = text("None set. Set one to gather everyone at a spot.", 14, Ui.FG_MUTED, false);
        gc.addView(regroupTv);
        LinearLayout gr = row();
        Button here = button("Regroup at my location", v -> {
            RideService s = RideService.instance;
            if (s == null || !RideService.running()) { toast("Start the ride first"); return; }
            String err = s.setRegroupHere();
            toast(err != null ? err : "Regroup point shared with the group");
        });
        here.setCompoundDrawables(Ui.icon(this, R.drawable.ic_flag, Ui.BANNER, 20), null, null, null);
        here.setCompoundDrawablePadding(dp(8));
        // Row 1: the main action, full width. Row 2: Navigate + Clear, equal halves (never squeezed).
        gc.addView(here, fullWidth());
        regroupGo = button("Navigate there", v -> { RideService s = RideService.instance; if (s != null) s.navigateToRegroup(); });
        regroupGo.setBackground(Ui.pressable(this, Ui.PRIMARY, 10));
        gr.addView(regroupGo, halfWidth());
        regroupClear = button("Clear regroup", v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Clear the regroup point?")
                .setMessage("It disappears for everyone in the group.")
                .setPositiveButton("Clear", (d, w) -> {
                    RideService s = RideService.instance;
                    if (s != null) s.clearRegroup();
                    onRideUpdate();
                    toast("Regroup point cleared for everyone");
                })
                .setNegativeButton("Cancel", null)
                .show());
        gr.addView(regroupClear, halfWidth());
        gc.addView(gr);
        gc.addView(text("To pick a place instead, search it under Destination and choose “Set as regroup point”.", 13, Ui.FG_MUTED, false));

        // --- Favourites ---
        LinearLayout fc = card(col, "Favourite contacts (one-tap call from the panel)");
        favBox = new LinearLayout(this);
        favBox.setOrientation(LinearLayout.VERTICAL);
        fc.addView(favBox);
        fc.addView(button("Add favourite (Home, Dad…)", v -> pickContact(REQ_PICK_FAV)));

        // --- Destination ---
        LinearLayout dc = card(col, "Destination (optional, shared with the group)");
        dc.addView(text("Helps keep gaps accurate if someone loses signal for long, and shows km to go.", 12, 0xFF9AA4AE, false));
        LinearLayout sr = row();
        destEt = edit("Search, e.g. Bangalore", "", InputType.TYPE_CLASS_TEXT);
        destEt.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        destEt.setOnEditorActionListener((v, a, e) -> { search(); return true; });
        sr.addView(destEt, weight());
        sr.addView(button("Search", v -> search()));
        dc.addView(sr);
        resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        dc.addView(resultsBox);
        Button nav = button("Navigate in Google Maps (two-wheeler)", v -> openGoogleMaps());
        dc.addView(nav);

        // --- Setup ---
        setupCard = card(col, "Setup (one time)");
        setupSummary = text("", 14, Ui.FG_MUTED, false);
        setupCard.addView(setupSummary);
        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        setupCard.addView(permBox);
        setupToggle = button("Show permissions", v -> { setupExpanded = !setupExpanded; refreshPerms(); });
        setupCard.addView(setupToggle);

        // --- Settings ---
        LinearLayout st = card(col, "Settings");
        voiceCb = new CheckBox(this);
        voiceCb.setText("Voice alerts (rider stopped, gap too big)");
        voiceCb.setTextColor(Ui.FG);
        voiceCb.setMinHeight(dp(48));
        voiceCb.setChecked(p.getBoolean("voice", true));
        voiceCb.setOnCheckedChangeListener((v, c) -> p.edit().putBoolean("voice", c).apply());
        st.addView(voiceCb);
        LinearLayout kr = row();
        kr.addView(text("Alert when a gap exceeds (km)", 14, Color.WHITE, false), weight());
        kmEt = edit("5", p.getString("gapKm", "5"), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        kmEt.setMinWidth(dp(70));
        kr.addView(kmEt);
        st.addView(kr);
        TextView bl = text("Server (all riders must use the same one)", 13, Ui.FG_MUTED, false);
        bl.setPadding(0, dp(8), 0, 0);
        st.addView(bl);
        brokerEt = edit(Prefs.DEFAULT_BROKER, p.getString("broker", Prefs.DEFAULT_BROKER), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        st.addView(brokerEt);
        st.addView(text("The app also uses two backup servers automatically.", 13, Ui.FG_MUTED, false));

        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        RideService.uiListener = this;
        RideService.appVisible = true;
        map.onResume();
        RideService s = RideService.instance;
        if (s != null) s.ensureOverlay();
        refreshPerms();
        onRideUpdate();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (RideService.uiListener == this) RideService.uiListener = null;
        RideService.appVisible = false;
        RideService sv = RideService.instance;
        if (sv != null) sv.ensureOverlay();
        map.onPause();
        saveSettings();
    }

    private void saveSettings() {
        p.edit()
                .putString("gapKm", kmEt.getText().toString().trim())
                .putString("broker", brokerEt.getText().toString().trim())
                .putBoolean("voice", voiceCb.isChecked())
                .apply();
    }

    // ---------------- Ride ----------------

    private void toggleRide() {
        if (RideService.running()) {
            startService(new Intent(this, RideService.class).setAction(RideService.ACTION_STOP));
            h.postDelayed(this::onRideUpdate, 300);
            return;
        }
        String name = nameEt.getText().toString().trim();
        String code = Crypto.normalize(codeEt.getText().toString());
        if (name.isEmpty()) { toast("Enter your name first"); return; }
        if (code.length() < 6) { toast("Trip code must be at least 6 letters/numbers"); return; }
        if (!hasLocation()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
            toast("Allow location, then press Start again");
            return;
        }
        saveSettings();
        p.edit().putString("name", name).putString("code", code).apply();
        codeEt.setText(code);
        startForegroundService(new Intent(this, RideService.class).setAction(RideService.ACTION_START));
        if (!Settings.canDrawOverlays(this)) toast("Allow \"Display over other apps\" below to get the floating panel");
        h.postDelayed(this::onRideUpdate, 500);
    }

    @Override
    public void onRideUpdate() {
        RideService s = RideService.instance;
        boolean run = RideService.running();
        startBtn.setText(run ? "Stop ride" : "Start ride");
        startBtn.setBackground(Ui.pressable(this, run ? Ui.DANGER : ACCENT, 12));
        startBtn.setTextColor(Color.WHITE);
        nameEt.setEnabled(!run);
        codeEt.setEnabled(!run);
        newCodeBtn.setEnabled(!run);
        brokerEt.setEnabled(!run);
        if (!run || s == null) {
            statusTv.setText("Not riding. Everyone: same trip code → Start ride → open Google Maps.");
            ridersTv.setText("Start the ride to see the others.");
            ridersTv.setVisibility(View.VISIBLE);
            showRiderRows(java.util.Collections.emptyList());
            map.view.setVisibility(View.GONE);
            msgLogTv.setText("");
            return;
        }
        statusTv.setText(s.statusText());
        List<Rider> list = s.sortedOthers();
        map.view.setVisibility(View.VISIBLE);
        map.setRegroup(s.regroupActive() ? new double[]{s.regroup.optDouble("la"), s.regroup.optDouble("lo")} : null);
        map.update(s.me(), list);
        if (s.regroupActive()) {
            Rider me = s.me();
            regroupTv.setText("Regroup at " + s.regroup.optString("name") + " (set by " + s.regroup.optString("by") + ")"
                    + (me != null && me.regroupDist >= 0 ? " · " + Fmt.dist(me.regroupDist) + " from you" : ""));
            regroupTv.setTextColor(Ui.BANNER);
        } else {
            regroupTv.setText("None set. Set one to gather everyone at a spot.");
            regroupTv.setTextColor(Ui.FG_MUTED);
        }
        regroupGo.setVisibility(s.regroupActive() ? View.VISIBLE : View.GONE);
        regroupClear.setVisibility(s.regroupActive() ? View.VISIBLE : View.GONE);
        ridersTv.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        if (list.isEmpty()) ridersTv.setText("Nobody else yet. Share code " + s.code() + " with your group.");
        showRiderRows(list);

        StringBuilder log = new StringBuilder();
        long now = System.currentTimeMillis();
        for (int i = s.messages.size() - 1; i >= 0 && i >= s.messages.size() - 5; i--) {
            RideService.QuickMsg q = s.messages.get(i);
            if (log.length() > 0) log.append('\n');
            log.append(q.name).append(": ").append(q.text)
                    .append("  · ").append(Fmt.ago(now - q.t)).append(now - q.t < 20_000 ? "" : " ago");
        }
        msgLogTv.setText(log);
    }

    private void showRiderRows(List<Rider> list) {
        long now = System.currentTimeMillis();
        while (riderRows.size() < list.size()) {
            TextView t = text("", 15, Color.WHITE, false);
            t.setPadding(dp(4), dp(8), dp(4), dp(8));
            t.setOnClickListener(v -> riderDialog((String) v.getTag()));
            riderRows.add(t);
            riderRowsBox.addView(t);
        }
        for (int i = 0; i < riderRows.size(); i++) {
            TextView t = riderRows.get(i);
            if (i < list.size()) {
                Rider r = list.get(i);
                SpannableStringBuilder sb = new SpannableStringBuilder(Fmt.riderLine(r, now));
                String cn = Contacts.riderContactName(this, r.id, r.name);
                int st = sb.length();
                sb.append(r.battery >= 0 ? "\n    Battery " + r.battery + "% · " : "\n    ");
                sb.append(cn != null ? "Linked to " + cn + " · tap to call" : "Tap to link a phone contact");
                sb.setSpan(new android.text.style.ForegroundColorSpan(cn != null ? Ui.AHEAD : Ui.FG_MUTED), st, sb.length(), 0);
                sb.setSpan(new android.text.style.RelativeSizeSpan(0.87f), st, sb.length(), 0);
                t.setText(sb);
                t.setTag(r.id);
                t.setVisibility(View.VISIBLE);
            } else {
                t.setVisibility(View.GONE);
            }
        }
        riderHint.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void riderDialog(String id) {
        RideService s = RideService.instance;
        Rider r = s == null ? null : s.findRider(id);
        if (r == null) return;
        String num = Contacts.riderNumber(this, r.id, r.name);
        String cn = Contacts.riderContactName(this, r.id, r.name);
        List<String> items = new java.util.ArrayList<>();
        List<Runnable> acts = new java.util.ArrayList<>();
        if (num != null) {
            items.add("Call " + (cn != null ? cn : r.name));
            acts.add(() -> callNumber(num));
        }
        items.add(num == null ? "Link " + r.name + " to a contact…" : "Change linked contact…");
        acts.add(() -> { pendingRiderId = r.id; pendingRiderName = r.name; pickContact(REQ_PICK_RIDER); });
        if (r.trail.hasHead) {
            items.add("Navigate to " + r.name + " in Google Maps");
            acts.add(() -> {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + r.trail.headLat + "," + r.trail.headLon + "&mode=l"));
                i.setPackage("com.google.android.apps.maps");
                try { startActivity(i); } catch (Exception e) { toast("Google Maps not found"); }
            });
        }
        items.add("Remove from list");
        acts.add(() -> { s.removeRider(r.id); toast(r.name + " removed (comes back if they send a new location)"); });
        new android.app.AlertDialog.Builder(this)
                .setTitle(r.name)
                .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .show();
    }

    // ---------------- Contacts & calling ----------------

    private void pickContact(int req) {
        try {
            startActivityForResult(Contacts.pickIntent(), req);
        } catch (Exception e) {
            toast("No contacts app found");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        String[] c = Contacts.readPicked(this, data.getData());
        if (c == null) { toast("Couldn't read that contact"); return; }
        if (requestCode == REQ_PICK_RIDER && pendingRiderId != null) {
            Contacts.linkRider(this, pendingRiderId, pendingRiderName, c[0], c[1]);
            toast(pendingRiderName + " → " + c[0]);
            pendingRiderId = null;
            onRideUpdate();
        } else if (requestCode == REQ_PICK_FAV) {
            EditText label = edit("Label, e.g. Home", c[0], InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            label.setTextColor(Color.WHITE);
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Favourite: " + c[0])
                    .setView(label)
                    .setPositiveButton("Save", (d, w) -> {
                        String l = label.getText().toString().trim();
                        Contacts.addFavourite(this, l.isEmpty() ? c[0] : l, c[1]);
                        refreshFavourites();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private void refreshFavourites() {
        favBox.removeAllViews();
        List<Contacts.Entry> favs = Contacts.favourites(this);
        if (favs.isEmpty()) favBox.addView(text("None yet.", 13, 0xFF6B7680, false));
        for (int i = 0; i < favs.size(); i++) {
            Contacts.Entry f = favs.get(i);
            final int idx = i;
            LinearLayout r = row();
            TextView ft = text(f.label + "\n" + f.number, 15, Ui.FG, false);
            ft.setCompoundDrawables(Ui.icon(this, R.drawable.ic_star, Ui.BEHIND, 22), null, null, null);
            ft.setCompoundDrawablePadding(dp(10));
            r.addView(ft, weight());
            r.addView(button("Call", v -> callNumber(f.number)));
            r.addView(button("Remove", v -> new android.app.AlertDialog.Builder(this)
                    .setTitle("Remove " + f.label + "?")
                    .setMessage("It will no longer appear on the Call panel.")
                    .setPositiveButton("Remove", (d, w) -> { Contacts.removeFavourite(this, idx); refreshFavourites(); })
                    .setNegativeButton("Cancel", null)
                    .show()));
            favBox.addView(r);
        }
    }

    private void callNumber(String num) {
        if (!Contacts.canCallDirectly(this)) {
            pendingCall = num;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQ_CALL);
            return;
        }
        Contacts.call(this, num);
    }

    private void handleLinkIntent(Intent i) {
        if (i == null || i.getStringExtra("linkRider") == null) return;
        pendingRiderId = i.getStringExtra("linkRider");
        pendingRiderName = i.getStringExtra("linkName");
        i.removeExtra("linkRider");
        toast("Pick a contact for " + pendingRiderName);
        pickContact(REQ_PICK_RIDER);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLinkIntent(intent);
    }

    /** Read-only link for family: opens in any browser, can't join or send messages. */
    private void shareWatch() {
        String code = Crypto.normalize(codeEt.getText().toString());
        if (code.length() < 6) { toast("Set the trip code first"); return; }
        String link = Prefs.VIEWER_URL + "#w=" + Crypto.watchCode(code);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, "Follow our bike ride live on the map, no app needed: " + link);
        startActivity(Intent.createChooser(i, "Share live link"));
    }

    private void shareCode() {
        String code = Crypto.normalize(codeEt.getText().toString());
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, "Join my GroupRide trip. Trip code: " + code);
        startActivity(Intent.createChooser(i, "Share trip code"));
    }

    // ---------------- Destination ----------------

    private void search() {
        String q = destEt.getText().toString().trim();
        if (q.isEmpty()) return;
        resultsBox.removeAllViews();
        resultsBox.addView(text("Searching…", 13, 0xFF9AA4AE, false));
        io.execute(() -> {
            try {
                List<RouteApi.Place> res = RouteApi.search(q);
                h.post(() -> showResults(res));
            } catch (Exception e) {
                h.post(() -> {
                    resultsBox.removeAllViews();
                    resultsBox.addView(text("Search failed: " + e.getMessage(), 13, Fmt.RED, false));
                });
            }
        });
    }

    private void showResults(List<RouteApi.Place> res) {
        resultsBox.removeAllViews();
        if (res.isEmpty()) {
            resultsBox.addView(text("No places found", 13, 0xFF9AA4AE, false));
            return;
        }
        for (RouteApi.Place pl : res) {
            Button b = button(pl.full, v -> {
                RideService s = RideService.instance;
                if (s == null || !RideService.running()) { toast("Start the ride first"); return; }
                new android.app.AlertDialog.Builder(this)
                        .setTitle(pl.name)
                        .setItems(new String[]{"Set as destination", "Set as regroup point"}, (d, w) -> {
                            String err = w == 0 ? s.setDestination(pl.name, pl.lat, pl.lon) : s.setRegroup(pl.name, pl.lat, pl.lon);
                            if (err != null) { toast(err); return; }
                            resultsBox.removeAllViews();
                            destEt.setText("");
                            toast(w == 0 ? "Destination shared with the group" : "Regroup point shared with the group");
                            onRideUpdate();
                        })
                        .show();
            });
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setTextSize(13);
            resultsBox.addView(b);
        }
    }

    private void openGoogleMaps() {
        RideService s = RideService.instance;
        JSONObject d = s != null ? s.dest : null;
        Intent i;
        if (d != null) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + d.optDouble("dla") + "," + d.optDouble("dlo") + "&mode=l"));
        } else {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"));
        }
        i.setPackage("com.google.android.apps.maps");
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            toast("Google Maps not found");
        }
    }

    // ---------------- Permissions ----------------

    private boolean hasLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void permRow(String title, String hint, boolean ok, String action, Runnable r) {
        LinearLayout row = row();
        row.setPadding(0, dp(6), 0, dp(6));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text((ok ? "✓  " : "!  ") + title + (ok ? "" : " — needed"), 15, ok ? Ui.AHEAD : Ui.BEHIND, true));
        if (hint != null) tx.addView(text(hint, 13, Ui.FG_MUTED, false));
        row.addView(tx, weight());
        if (!ok) {
            Button b = button(action, v -> r.run());
            b.setBackground(Ui.pressable(this, Ui.PRIMARY, 10));
            row.addView(b);
            permsMissing++;
        }
        permBox.addView(row);
    }

    private void refreshPerms() {
        permBox.removeAllViews();
        permsMissing = 0;
        permRow("Location", "Needed to share where you are", hasLocation(), "Allow", () ->
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC));
        permRow("Display over other apps", "Shows the floating panel on top of Google Maps", Settings.canDrawOverlays(this), "Allow", () ->
                safeStart(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        boolean na = MusicControl.hasAccess(this);
        permRow("Notification access (music)", na ? "Song names + Spotify/YT Music control"
                        : "For song names and reliable Spotify/YT Music control. If Android says \"Restricted setting\": tap App info → ⋮ (top-right) → Allow restricted settings, then try again.",
                na, "Allow", () -> safeStart(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        if (!na) {
            LinearLayout r = row();
            r.addView(new View(this), weight());
            r.addView(button("App info", v -> safeStart(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));
            permBox.addView(r);
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        permRow("No battery restrictions", "Stops Android from killing the app mid-ride", pm.isIgnoringBatteryOptimizations(getPackageName()), "Allow", () ->
                safeStart(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))));
        if (Build.VERSION.SDK_INT >= 33) {
            permRow("Notifications", "Ride status, Stop button, and messages from riders", checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED, "Allow", () ->
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF));
        }
        permRow("Phone calls", "Call riders and favourites with one tap (otherwise opens the dialer)", Contacts.canCallDirectly(this), "Allow", () ->
                requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQ_CALL));
        // Progressive disclosure: anything missing → card goes to the top, expanded.
        // All granted → one summary line at the bottom, details on demand.
        boolean ok = permsMissing == 0;
        int want = ok ? colRoot.getChildCount() - 1 : 2;
        if (colRoot.indexOfChild(setupCard) != want) {
            colRoot.removeView(setupCard);
            colRoot.addView(setupCard, Math.min(want, colRoot.getChildCount()));
        }
        setupSummary.setText(ok ? "✓  All set — every permission is granted." : permsMissing + " permission(s) still needed before the ride:");
        setupSummary.setTextColor(ok ? Ui.AHEAD : Ui.BEHIND);
        permBox.setVisibility(ok && !setupExpanded ? View.GONE : View.VISIBLE);
        setupToggle.setVisibility(ok ? View.VISIBLE : View.GONE);
        setupToggle.setText(setupExpanded ? "Hide permissions" : "Show permissions");
    }

    private void safeStart(Intent i) {
        try {
            startActivity(i);
        } catch (Exception e) {
            toast("Open Settings → Apps → GroupRide to allow this");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CALL && pendingCall != null) {
            Contacts.call(this, pendingCall); // direct call if granted, dialer otherwise
            pendingCall = null;
        }
        refreshPerms();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        map.destroy();
        super.onDestroy();
    }
}
