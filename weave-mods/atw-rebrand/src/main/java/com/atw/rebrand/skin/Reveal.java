package com.atw.rebrand.skin;

import org.lwjgl.opengl.Display;

/** The loading screen becoming the main menu, and the game asking the launcher to see it out. Times are milliseconds. */
public final class Reveal {
    private static final float LOGO = 520, LENGTH = 1000;
    private static final long FRESH = 10_000_000_000L;
    private static float time = -1;
    private static final long GIVE_UP = 900_000_000L;
    private static long last, leftAt;
    private static boolean over, sounded;

    private Reveal() {}

    /** Once per main menu frame. A slow first frame must not skip the motion. */
    static void tick() {
        long now = System.nanoTime();
        float step = Math.min(33, (now - last) / 1_000_000f);
        last = now;
        if (!over && time < 0) {
            // Only straight after loading; not when a server was joined first.
            if (Loading.lastDrawn == 0 || now - Loading.lastDrawn > FRESH) over = true;
            else time = 0;
        } else if (time > 0 || time == 0 && Show.uncovered()) time += Math.max(0.01f, step);
        if (time > LENGTH) { time = -1; over = true; }
        // The chord, with a note for each button at the moment it drops.
        if (time > 0 && !sounded) { sounded = true; Sounds.play("ready"); }
    }

    /** Nobody will see the menu arrive. */
    static void skip() { time = -1; over = true; }

    static boolean running() { return time >= 0; }

    static float time() { return time; }

    /** How far the logo and bar have moved from the loading screen to the menu. */
    static float moved() { return time < 0 ? 1 : Show.CALM ? 1 : inOut(time / LOGO); }

    /** 0 to 1 for something that arrives at a given time. */
    static float in(float at, float length) { return time < 0 ? 1 : out((time - at) / length); }

    /** Runs a painter faded and raised by what is left of its arrival. */
    static void arriving(float shown, float distance, Runnable painter) {
        if (shown <= 0.004f) return;
        float alpha = Paint.alpha, lift = Paint.lift;
        Paint.alpha = alpha * shown;
        Paint.lift = Show.CALM ? lift : lift + (1 - shown) * distance * Paint.s;
        try { painter.run(); }
        finally { Paint.alpha = alpha; Paint.lift = lift; }
    }

    /** The Quit button. The game ends at the next question below. */
    static boolean quit() {
        if (leftAt == 0) { leftAt = System.nanoTime(); Show.tell("quit", ""); }
        return true;
    }

    /**
     * In place of the game's own question whether its window was told to close. The launcher keeps
     * the last picture and fades it (src/launch/closefade.h). If it does not answer, the game just ends.
     */
    public static boolean closeRequested() {
        boolean asked = Display.isCloseRequested();
        if (!Show.present()) return asked;
        if (asked) quit();
        return leftAt != 0 && (Show.told("over") || System.nanoTime() - leftAt > GIVE_UP);
    }

    // ---- The launcher's curves (easeOut and easeInOut in src/launch/launchshow.cpp) ----

    static float out(float x) { return bezier(0.23, 1, 0.32, 1, x); }

    static float inOut(float x) { return bezier(0.77, 0, 0.175, 1, x); }

    private static float bezier(double x1, double y1, double x2, double y2, double x) {
        if (x <= 0) return 0;
        if (x >= 1) return 1;
        double low = 0, high = 1, t = x;
        for (int i = 0; i < 20; i++) {
            if (at(x1, x2, t) < x) low = t; else high = t;
            t = (low + high) / 2;
        }
        return (float) at(y1, y2, t);
    }

    private static double at(double a, double b, double t) { return 3 * a * t * (1 - t) * (1 - t) + 3 * b * t * t * (1 - t) + t * t * t; }
}
