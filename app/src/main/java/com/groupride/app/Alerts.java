package com.groupride.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.List;
import java.util.Locale;

/** Spoken alerts (music ducks while it talks): rider stopped, gap got too big. */
final class Alerts implements TextToSpeech.OnInitListener {
    private final Context ctx;
    private final TextToSpeech tts;
    private final AudioManager am;
    private final AudioFocusRequest focus;
    private boolean ready;
    private int seq;

    Alerts(Context c) {
        ctx = c.getApplicationContext();
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs).build();
        tts = new TextToSpeech(ctx, this);
        tts.setAudioAttributes(attrs);
    }

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS) return;
        int r = tts.setLanguage(new Locale("en", "IN"));
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale.US);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) { if (!tts.isSpeaking()) am.abandonAudioFocusRequest(focus); }
            @Override public void onError(String id) { am.abandonAudioFocusRequest(focus); }
        });
        ready = true;
    }

    void say(String text) {
        if (!Prefs.get(ctx).getBoolean("voice", true)) return;
        sayAlways(text);
    }

    /** Spoken even when automatic alerts are off — used for messages from other riders. */
    void sayAlways(String text) {
        if (!ready) return;
        am.requestAudioFocus(focus);
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "gr" + (seq++));
    }

    void check(List<Rider> others, long now) {
        double km = Prefs.gapAlertKm(ctx);
        for (Rider r : others) {
            boolean fresh = r.fixAge(now) < 60_000;
            long stop = r.trail.stoppedSince();
            if (fresh && stop > 0 && r.trail.headT - stop >= 120_000) {
                if (!r.alertStop) { r.alertStop = true; say(r.name + " has stopped"); }
            } else if (stop < 0) {
                r.alertStop = false;
            }

            if (fresh && r.battery > 0 && r.battery <= 15 && !r.alertBattery) {
                r.alertBattery = true;
                say(r.name + "'s phone battery is at " + r.battery + " percent");
            } else if (r.battery > 25) {
                r.alertBattery = false;
            }

            GapEngine.Gap g = r.gap;
            boolean measured = "trail".equals(g.method) || "route".equals(g.method);
            if (km > 0 && measured && fresh) {
                if (!r.alertGap && g.meters > km * 1000) {
                    r.alertGap = true;
                    long k = Math.round(g.meters / 1000);
                    say(r.name + " is " + k + " kilometres " + (g.dir == GapEngine.AHEAD ? "ahead" : "behind"));
                } else if (r.alertGap && g.meters < km * 800) {
                    r.alertGap = false;
                }
            }
        }
    }

    void shutdown() {
        try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {}
        am.abandonAudioFocusRequest(focus);
    }
}
