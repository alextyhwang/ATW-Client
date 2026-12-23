package com.atw.modern.test;

/** The time the controls of a screen take to draw, which a cap on the frame rate cannot hide. */
public final class Cost {
    private static long begun, spent;
    private static int depth, widgets, frames, left;

    private Cost() {}

    static void begin(int count) {
        spent = widgets = frames = 0;
        left = count;
    }

    public static void enter() {
        if (depth++ == 0) begun = System.nanoTime();
    }

    public static void leave() {
        if (--depth != 0 || left <= 0) return;
        spent += System.nanoTime() - begun;
        widgets++;
    }

    static void frame() {
        if (left <= 0) return;
        frames++;
        if (--left == 0) System.out.println(String.format(java.util.Locale.ROOT, "[ATWTEST] COST %.3f ms a frame for %d controls", spent / 1e6 / frames, widgets / frames));
    }
}
