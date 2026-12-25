package com.atw.optimalzone.map;

/**
 * The change between the map of the surface and that of a room. The old one stays, and the new one grows over it from the player outwards, with a soft edge. Who turns
 * round halfway sees it go back from where it is. Everything else on the map is drawn once, over both.
 */
public final class MapChange {
    private static final boolean CALM = Boolean.getBoolean("atw.calm");
    /** Milliseconds. The short one is a plain fade, for less motion. Not final, so that a test can look at it slowly. */
    static int time = CALM ? 120 : 340;
    /** How wide the soft edge is, in map pixels, and how much of the ground covers what lies below it. */
    private static final float SOFT = 14, COVERS = 240 / 255F;
    /** After so long without a picture nobody sees where it was. */
    private static final long MISSED = 250_000_000L;

    /** Takes four corners for each part of the ground, around the middle of the map. */
    public interface Corner {
        void at(float x, float y, float alpha);
    }

    /** Which map lies on top while it changes, and which one is there alone otherwise. */
    private boolean top, only;
    private boolean running;
    private float shown, from, to;
    private long start, last;

    /** Without a change: another world, or the map was switched off. */
    void set(boolean room) {
        only = room;
        running = false;
    }

    /** Which map it is to be. Costs nothing while that stays the same. */
    void aim(boolean room, long now) {
        if (running ? to == (room == top ? 1 : 0) : room == only) return;
        if (!running) {
            running = true;
            top = room;
            shown = 0;
            last = now;
        }
        from = shown;
        to = room == top ? 1 : 0;
        start = now;
    }

    /** Once a frame, before anything is asked. */
    public void step(long now) {
        if (!running) return;
        double part = (now - start) / 1e6 / (time * Math.max(0.4, Math.abs(to - from)));
        if (part >= 1 || now - last > MISSED) {
            only = to == 1 == top;
            running = false;
        }
        shown = from + (to - from) * curve(part);
        last = now;
    }

    public boolean running() { return running; }

    /** Whether the lower one, or the only one, is that of the room. */
    public boolean roomBelow() { return running ? !top : only; }

    /** Whether the room's is there alone. */
    boolean resting(boolean room) { return !running && only == room; }

    /** For tests. */
    @Override public String toString() {
        return running ? String.format(java.util.Locale.ROOT, "%s over %s %.2f to %.0f", top ? "room" : "surface", top ? "surface" : "room", shown, to) : only ? "room" : "surface";
    }

    /** How much of the room's map there is, 0 to 1. For what glides from one to the other. */
    public float room() { return !running ? only ? 1 : 0 : top ? shown : 1 - shown; }

    /** The ground of one of the two while they change. radius is half of the map's side. */
    public void ground(boolean upper, float radius, boolean round, Corner to) {
        float end = round ? radius : radius * 1.4143F, edge = shown * (end + 2 * SOFT);
        if (CALM) {
            // Together they cover as much as one alone.
            float alpha = upper ? shown : (1 - shown) / (1 - COVERS * shown);
            band(0, end, alpha, alpha, radius, round, to);
        } else if (upper) {
            band(0, edge - SOFT, 1, 1, radius, round, to);
            band(edge - SOFT, edge, 1, 0, radius, round, to);
        } else {
            // It goes where the upper one covers it all, so that nothing changes when it is gone.
            band(edge - 2 * SOFT, edge - SOFT, 0, 1, radius, round, to);
            band(edge - SOFT, end, 1, 1, radius, round, to);
        }
    }

    /** From one distance to another, with the alpha between the two, and only what lies on the map. */
    private static void band(float inner, float outer, float in, float out, float radius, boolean round, Corner to) {
        if (outer <= 0) return;
        for (int i = MinimapCircle.SEGMENTS; i > 0; i--) {
            float one = limit(i, radius, round), two = limit(i - 1, radius, round);
            if (inner >= one && inner >= two) continue;
            corner(i, Math.max(0, inner), one, inner, outer, in, out, to);
            corner(i, outer, one, inner, outer, in, out, to);
            corner(i - 1, outer, two, inner, outer, in, out, to);
            corner(i - 1, Math.max(0, inner), two, inner, outer, in, out, to);
        }
    }

    private static float limit(int segment, float radius, boolean round) {
        return round ? radius : radius / Math.max(Math.abs(MinimapCircle.x(segment)), Math.abs(MinimapCircle.y(segment)));
    }

    private static void corner(int segment, float away, float limit, float inner, float outer, float in, float out, Corner to) {
        away = Math.min(away, limit);
        to.at(MinimapCircle.x(segment) * away, MinimapCircle.y(segment) * away, in + (out - in) * Math.max(0, Math.min(1, (away - inner) / (outer - inner))));
    }

    /** Slow at both ends, like the menus' own curve for what moves (Reveal.inOut in ATW Rebrand). That one makes most of its way within a tenth of a second, which on a map looks like a jump. */
    static float curve(double x) {
        if (x <= 0) return 0;
        if (x >= 1) return 1;
        double low = 0, high = 1, t = x;
        for (int i = 0; i < 20; i++) {
            if (bezier(0.45, 0.25, t) < x) low = t; else high = t;
            t = (low + high) / 2;
        }
        return (float) bezier(0, 1, t);
    }

    private static double bezier(double a, double b, double t) {
        return 3 * a * t * (1 - t) * (1 - t) + 3 * b * t * t * (1 - t) + t * t * t;
    }
}
