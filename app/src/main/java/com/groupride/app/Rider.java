package com.groupride.app;

final class Rider {
    final String id;
    String name = "Rider";
    int color;
    final Trail trail = new Trail();
    double speed;          // m/s at last fix
    long lastHeard;        // local time of last message of any kind
    GapEngine.Gap gap = new GapEngine.Gap();
    double remaining = -1; // metres to destination along planned route, -1 unknown
    int battery = -1;      // phone battery %, -1 unknown
    double regroupDist = -1; // m to the active regroup point, -1 none
    boolean alertBattery;
    boolean alertStop, alertGap;

    Rider(String id) {
        this.id = id;
    }

    /** Milliseconds since this rider's last GPS fix, or Long.MAX_VALUE if none. */
    long fixAge(long now) {
        return trail.hasHead ? Math.max(0, now - trail.headT) : Long.MAX_VALUE;
    }
}
