package com.groupride.app;

import java.util.Arrays;

/** Google encoded-polyline format, precision 1e5 (same as OSRM's default). */
final class Polyline {
    private Polyline() {}

    static String encode(double[] la, double[] lo, int from, int to) {
        StringBuilder sb = new StringBuilder();
        long pa = 0, po = 0;
        for (int i = from; i < to; i++) {
            long a = Math.round(la[i] * 1e5), o = Math.round(lo[i] * 1e5);
            enc(a - pa, sb);
            enc(o - po, sb);
            pa = a;
            po = o;
        }
        return sb.toString();
    }

    private static void enc(long v, StringBuilder sb) {
        v = v < 0 ? ~(v << 1) : (v << 1);
        while (v >= 0x20) {
            sb.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        sb.append((char) (v + 63));
    }

    /** Returns {lats, lons}. */
    static double[][] decode(String s) {
        double[] la = new double[Math.max(16, s.length() / 4)], lo = new double[la.length];
        int n = 0, i = 0, len = s.length();
        long a = 0, o = 0;
        while (i < len) {
            long[] r = dec(s, i);
            a += r[0];
            i = (int) r[1];
            if (i >= len) break;
            r = dec(s, i);
            o += r[0];
            i = (int) r[1];
            if (n == la.length) {
                la = Arrays.copyOf(la, n * 2);
                lo = Arrays.copyOf(lo, n * 2);
            }
            la[n] = a / 1e5;
            lo[n] = o / 1e5;
            n++;
        }
        return new double[][]{Arrays.copyOf(la, n), Arrays.copyOf(lo, n)};
    }

    private static long[] dec(String s, int i) {
        long result = 0;
        int shift = 0, b;
        do {
            b = s.charAt(i++) - 63;
            result |= (long) (b & 0x1f) << shift;
            shift += 5;
        } while (b >= 0x20 && i < s.length());
        long v = (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
        return new long[]{v, i};
    }
}
