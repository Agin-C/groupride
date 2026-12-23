package com.groupride.app;

final class Geo {
    static final double R = 6371008.8;
    static final double DEG = Math.PI / 180.0;

    private Geo() {}

    /** Great-circle distance in metres. */
    static double dist(double la1, double lo1, double la2, double lo2) {
        double dLa = (la2 - la1) * DEG, dLo = (lo2 - lo1) * DEG;
        double s1 = Math.sin(dLa / 2), s2 = Math.sin(dLo / 2);
        double a = s1 * s1 + Math.cos(la1 * DEG) * Math.cos(la2 * DEG) * s2 * s2;
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /**
     * Projects point P onto segment A-B (local flat approximation, fine for short segments).
     * out[0] = fraction along A-B (0..1), out[1] = distance from P to the segment in metres.
     */
    static void project(double pla, double plo, double ala, double alo, double bla, double blo, double[] out) {
        double ky = DEG * R, kx = Math.cos(pla * DEG) * ky;
        double ax = (alo - plo) * kx, ay = (ala - pla) * ky;
        double bx = (blo - plo) * kx, by = (bla - pla) * ky;
        double dx = bx - ax, dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double f = len2 < 1e-9 ? 0 : -(ax * dx + ay * dy) / len2;
        if (f < 0) f = 0;
        else if (f > 1) f = 1;
        double cx = ax + f * dx, cy = ay + f * dy;
        out[0] = f;
        out[1] = Math.sqrt(cx * cx + cy * cy);
    }
}
