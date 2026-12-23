package com.groupride.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Controls whichever music app is playing (Spotify, YouTube Music, ...).
 * With notification access: uses that app's media session directly and shows the song name.
 * Without it: falls back to sending media keys, which still controls the active player.
 */
final class MusicControl implements MediaSessionManager.OnActiveSessionsChangedListener {
    static final String SPOTIFY = "com.spotify.music";
    static final String YT_MUSIC = "com.google.android.apps.youtube.music";

    private final Context ctx;
    private final Runnable onChange;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ComponentName comp;
    private final MediaSessionManager msm;
    private boolean listening;
    private List<MediaController> sessions = new ArrayList<>();
    private MediaController current;
    private String preferredPkg;

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { choose(); onChange.run(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { onChange.run(); }
        @Override public void onSessionDestroyed() { refresh(); }
    };

    MusicControl(Context c, Runnable onChange) {
        this.ctx = c.getApplicationContext();
        this.onChange = onChange;
        this.comp = new ComponentName(ctx, MediaListener.class);
        this.msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
        this.preferredPkg = Prefs.get(ctx).getString("musicPkg", null);
        refresh();
    }

    static boolean hasAccess(Context c) {
        String flat = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(c.getPackageName());
    }

    boolean hasAccess() { return hasAccess(ctx); }

    void refresh() {
        if (!hasAccess(ctx)) {
            setCurrent(null);
            sessions = new ArrayList<>();
            onChange.run();
            return;
        }
        try {
            if (!listening) {
                msm.addOnActiveSessionsChangedListener(this, comp, main);
                listening = true;
            }
            onActiveSessionsChanged(msm.getActiveSessions(comp));
        } catch (SecurityException e) {
            Log.w("Music", "no session access", e);
        }
    }

    @Override
    public void onActiveSessionsChanged(List<MediaController> list) {
        sessions = list != null ? new ArrayList<>(list) : new ArrayList<>();
        choose();
        onChange.run();
    }

    private static boolean isPlaying(MediaController c) {
        PlaybackState s = c.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING
                || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    private void choose() {
        MediaController pick = null;
        for (MediaController c : sessions) if (isPlaying(c)) { pick = c; break; }
        if (pick == null && current != null)
            for (MediaController c : sessions) if (c.getPackageName().equals(current.getPackageName())) { pick = c; break; }
        if (pick == null && preferredPkg != null)
            for (MediaController c : sessions) if (c.getPackageName().equals(preferredPkg)) { pick = c; break; }
        if (pick == null && !sessions.isEmpty()) pick = sessions.get(0);
        setCurrent(pick);
    }

    private void setCurrent(MediaController c) {
        if (c != null && current != null && c.getSessionToken().equals(current.getSessionToken())) return;
        if (current != null) {
            try { current.unregisterCallback(cb); } catch (Exception ignored) {}
        }
        current = c;
        if (c != null) {
            c.registerCallback(cb, main);
            preferredPkg = c.getPackageName();
            Prefs.get(ctx).edit().putString("musicPkg", preferredPkg).apply();
        }
    }

    boolean isPlaying() {
        return current != null && isPlaying(current);
    }

    String title() {
        if (current == null) {
            return hasAccess(ctx) ? "Start Spotify or YT Music" : "Music (allow notification access for song names)";
        }
        MediaMetadata m = current.getMetadata();
        if (m == null) return "";
        String t = m.getString(MediaMetadata.METADATA_KEY_TITLE);
        String a = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (t == null) t = "";
        return a == null || a.isEmpty() ? t : t + " — " + a;
    }

    String source() {
        if (current == null) return hasAccess(ctx) ? "" : "♪";
        String pkg = current.getPackageName();
        String label = label(pkg);
        return sessions.size() > 1 ? label + " ⇄" : label;
    }

    private String label(String pkg) {
        if (SPOTIFY.equals(pkg)) return "Spotify";
        if (YT_MUSIC.equals(pkg)) return "YT Music";
        if ("com.google.android.youtube".equals(pkg)) return "YouTube";
        try {
            PackageManager pm = ctx.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    void playPause() {
        if (current != null) {
            if (isPlaying(current)) current.getTransportControls().pause();
            else current.getTransportControls().play();
        } else {
            sendKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        }
    }

    void next() {
        if (current != null) current.getTransportControls().skipToNext();
        else sendKey(KeyEvent.KEYCODE_MEDIA_NEXT);
    }

    void prev() {
        if (current != null) current.getTransportControls().skipToPrevious();
        else sendKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }

    /** Switch between Spotify / YT Music when both have a session. */
    void cycle() {
        if (sessions.size() < 2 || current == null) return;
        int idx = 0;
        for (int i = 0; i < sessions.size(); i++)
            if (sessions.get(i).getSessionToken().equals(current.getSessionToken())) idx = i;
        MediaController next = sessions.get((idx + 1) % sessions.size());
        boolean wasPlaying = isPlaying(current);
        if (wasPlaying) current.getTransportControls().pause();
        setCurrent(next);
        if (wasPlaying) next.getTransportControls().play();
        onChange.run();
    }

    /** Opens the current music app (or Spotify / YT Music if none is active). */
    void openApp() {
        String[] candidates = {current != null ? current.getPackageName() : preferredPkg, SPOTIFY, YT_MUSIC};
        PackageManager pm = ctx.getPackageManager();
        for (String pkg : candidates) {
            if (pkg == null) continue;
            Intent i = pm.getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { ctx.startActivity(i); return; } catch (Exception ignored) {}
            }
        }
    }

    private void sendKey(int code) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        long t = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
    }

    void release() {
        try { if (listening) msm.removeOnActiveSessionsChangedListener(this); } catch (Exception ignored) {}
        listening = false;
        if (current != null) {
            try { current.unregisterCallback(cb); } catch (Exception ignored) {}
        }
        current = null;
    }
}
