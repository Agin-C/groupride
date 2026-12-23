package com.groupride.app;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import java.util.List;
import java.util.Locale;

/** Text formatting shared by the floating panel, the app screen and the notification. */
final class Fmt {
    static final int GREEN = Ui.AHEAD, ORANGE = Ui.BEHIND, CYAN = Ui.INFO, GREY = Ui.FG_MUTED,
            RED = Ui.ALERT, WHITE = Ui.FG;

    private Fmt() {}

    static String dist(double m) {
        if (m < 0) return "?";
        if (m < 950) return (Math.round(m / 10.0) * 10) + " m";
        double km = m / 1000.0;
        return km < 100 ? String.format(Locale.US, "%.1f km", km) : Math.round(km) + " km";
    }

    static String distShort(double m) {
        if (m < 0) return "?";
        if (m < 950) return (Math.round(m / 10.0) * 10) + "m";
        double km = m / 1000.0;
        return km < 100 ? String.format(Locale.US, "%.1fk", km) : Math.round(km) + "k";
    }

    static String dur(long s) {
        if (s < 0) return "?";
        if (s < 60) return s + " s";
        long min = Math.round(s / 60.0);
        if (min < 60) return min + " min";
        return (min / 60) + " h " + String.format(Locale.US, "%02d", min % 60);
    }

    static String ago(long ms) {
        long s = ms / 1000;
        if (s < 20) return "now";
        if (s < 60) return s + " s";
        return dur(s);
    }

    /** "▲ 3.2 km · 4 min" etc. Returns the text and its colour via out[0]. */
    static String gapText(GapEngine.Gap g, int[] color) {
        switch (g.method) {
            case "trail":
            case "route": {
                String arrow = g.dir == GapEngine.AHEAD ? "▲ " : "▼ ";
                color[0] = g.dir == GapEngine.AHEAD ? GREEN : ORANGE;
                String t = arrow + (g.approx ? "~" : "") + dist(g.meters);
                if (g.seconds >= 0) t += " · " + (g.approx ? "~" : "") + dur(g.seconds);
                return t;
            }
            case "together":
                color[0] = CYAN;
                return "● with you";
            case "direct":
                color[0] = GREY;
                return "↔ " + dist(g.meters) + " away";
            default:
                color[0] = GREY;
                return "waiting for location";
        }
    }

    /** Big right-hand value: "▲ 4.2 km", "▼ 650 m", "WITH YOU", "↔ 4.3 km", "—". */
    static String gapMain(GapEngine.Gap g, int[] color) {
        switch (g.method) {
            case "trail":
            case "route":
                color[0] = g.dir == GapEngine.AHEAD ? GREEN : ORANGE;
                return (g.dir == GapEngine.AHEAD ? "▲ " : "▼ ") + (g.approx ? "~" : "") + dist(g.meters);
            case "together":
                color[0] = CYAN;
                return "WITH YOU";
            case "direct":
                color[0] = GREY;
                return "↔ " + dist(g.meters);
            default:
                color[0] = GREY;
                return "—";
        }
    }

    /** Small line under it: "4 min ahead", "1 min behind", "straight line", "no location". */
    static String gapSub(GapEngine.Gap g) {
        switch (g.method) {
            case "trail":
            case "route":
                return (g.seconds >= 0 ? (g.approx ? "~" : "") + dur(g.seconds) + " " : "")
                        + (g.dir == GapEngine.AHEAD ? "ahead" : "behind");
            case "together":
                return "same spot";
            case "direct":
                return "straight line";
            default:
                return "no location yet";
        }
    }

    static String detail(Rider r, long now) {
        StringBuilder sb = new StringBuilder();
        long age = r.fixAge(now);
        long stop = r.trail.stoppedSince();
        if (age > 60_000) {
            sb.append(age == Long.MAX_VALUE ? "no location yet" : "last update " + ago(age) + " ago");
        } else if (stop > 0) {
            sb.append("STOPPED ").append(ago(r.trail.headT - stop));
        } else {
            sb.append(Math.round(r.speed * 3.6)).append(" km/h");
        }
        if (r.battery >= 0 && r.battery <= 30) sb.append(" · battery ").append(r.battery).append("%"); // most urgent first
        if (r.remaining >= 0 && r.regroupDist < 0) sb.append(" · ").append(dist(r.remaining)).append(" to go");
        if (r.regroupDist >= 0) sb.append(" · ").append(dist(r.regroupDist)).append(" to regroup");
        return sb.toString();
    }

    static CharSequence riderLine(Rider r, long now) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int s = sb.length();
        sb.append("● ");
        sb.setSpan(new ForegroundColorSpan(r.color), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s = sb.length();
        sb.append(r.name);
        sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append("  ");
        int[] col = new int[1];
        String gt = gapText(r.gap, col);
        s = sb.length();
        sb.append(gt);
        sb.setSpan(new ForegroundColorSpan(col[0]), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new RelativeSizeSpan(1.1f), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append("\n");
        s = sb.length();
        String d = detail(r, now);
        sb.append("    ").append(d);
        boolean alarm = d.startsWith("STOPPED") || d.startsWith("last update");
        sb.setSpan(new ForegroundColorSpan(alarm ? RED : GREY), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new RelativeSizeSpan(0.87f), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    /** Compact one-line summary for the collapsed bubble. */
    static CharSequence pill(List<Rider> riders, long now) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (riders.isEmpty()) {
            sb.append("GroupRide · waiting");
            return sb;
        }
        for (Rider r : riders) {
            if (sb.length() > 0) sb.append("   ");
            int s = sb.length();
            sb.append("●");
            sb.setSpan(new ForegroundColorSpan(r.color), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            String t;
            int c;
            GapEngine.Gap g = r.gap;
            if ("trail".equals(g.method) || "route".equals(g.method)) {
                t = (g.dir == GapEngine.AHEAD ? "▲" : "▼") + distShort(g.meters);
                c = g.dir == GapEngine.AHEAD ? GREEN : ORANGE;
            } else if ("together".equals(g.method)) {
                t = "=";
                c = CYAN;
            } else if ("direct".equals(g.method)) {
                t = "↔" + distShort(g.meters);
                c = GREY;
            } else {
                t = "?";
                c = GREY;
            }
            if (r.trail.stoppedSince() > 0 && r.fixAge(now) < 60_000) {
                t += " STOP";
                c = RED;
            }
            s = sb.length();
            sb.append(t);
            sb.setSpan(new ForegroundColorSpan(c), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    /** Plain text for the notification. */
    static String plain(List<Rider> riders) {
        if (riders.isEmpty()) return "Waiting for other riders to join";
        StringBuilder sb = new StringBuilder();
        int[] c = new int[1];
        for (Rider r : riders) {
            if (sb.length() > 0) sb.append("   ");
            sb.append(r.name).append(' ').append(gapText(r.gap, c));
        }
        return sb.toString();
    }
}
