package com.atw.rebrand.skin;

import java.util.function.IntConsumer;

/**
 * A turn of the wheel, or two fingers on a trackpad. A notch is one big step, so a list eases to where it leads. Fingers send many small
 * steps with their own momentum, so a list follows them as they are. The pages only hand the amount on; {@link Scroll} asks here what it was.
 */
public final class Wheel {
    /** One notch, as Windows and LWJGL 2 count it. */
    public static final int NOTCH = 120;
    /** Design pixels for one unit of a notch. */
    private static final float STEP = 0.9f;
    private static final long GESTURE = 250_000_000L, LIVELY = 1_000_000_000L;
    /** Set while a page is being told. */
    private static boolean told, momentum;
    private static float distance;
    private static boolean fine;
    private static long last = System.nanoTime() - LIVELY;
    /** The list the fingers moved, which alone gets their momentum. */
    private static Object moved;
    private static float rest;

    private Wheel() {}

    /** From systems that do not say what kind it is. units: up is positive. */
    public static void units(double units, IntConsumer page) { units(units, System.nanoTime(), page); }

    static void units(double units, long now, IntConsumer page) {
        if (units == 0) return;
        double notches = Math.abs(units) / NOTCH;
        boolean whole = notches > 0.5 && Math.abs(notches - Math.rint(notches)) < 0.001;
        // A quick swipe can hit a whole notch by chance, so a gesture that began with small steps stays one.
        fine = !whole || fine && now - last < GESTURE;
        tell(units, fine, (float) units * STEP, false, now, page);
    }

    /** Exact, from macOS: real pixels the fingers moved. */
    public static void pixels(double pixels, boolean momentum, IntConsumer page) {
        fine = true;
        if (pixels != 0) tell(pixels, true, (float) pixels / Paint.s, momentum, System.nanoTime(), page);
    }

    /** A mouse with notches on the Mac. macOS counts lines, a tenth for a slow notch and many for a quick one. */
    public static void lines(double lines, IntConsumer page) {
        fine = false;
        if (lines != 0) tell(Math.signum(lines) * Math.max(1, Math.min(3, Math.abs(lines))) * NOTCH, false, 0, false, System.nanoTime(), page);
    }

    private static void tell(double units, boolean small, float way, boolean after, long now, IntConsumer page) {
        last = now;
        distance = way;
        momentum = after;
        told = small;
        int amount = (int) Math.round(units);
        try { page.accept(amount != 0 ? amount : units > 0 ? 1 : -1); }
        finally { told = momentum = false; }
    }

    /** Whether the list should follow at once, by {@link #distance}. */
    static boolean follows() { return told; }

    /** Design pixels for this list, up is positive. What the fingers gave one list does not run on in the next. */
    static float distance(Object list) {
        if (momentum && moved != list) return 0;
        moved = list;
        return distance;
    }

    /** The same in real pixels, for lists of the game, or NaN for a notch. */
    public static float real(Object list) { return told ? distance(list) * Paint.s : Float.NaN; }

    /** For lists that only move by whole rows: how many, up is positive. */
    static int rows(int amount, float row) {
        if (!told) { rest = 0; return Integer.signum(amount); }
        if (rest * distance < 0) rest = 0;
        rest += distance;
        int rows = (int) (rest / row);
        rest -= rows * row;
        return rows;
    }

    static void keep() { last = System.nanoTime(); }

    /** Something moves, so the menu needs every frame the screen can show. */
    public static boolean lively() { return System.nanoTime() - last < LIVELY; }

    /** The game shows menus without a world at 30 or 60 frames a second. While a list moves, it is what the screen can do. */
    public static int frames(int limit, int screen) {
        return limit <= 60 && lively() ? Math.max(limit, screen > 0 ? Math.min(screen, 240) : 120) : limit;
    }
}
