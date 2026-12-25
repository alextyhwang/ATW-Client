package com.atw.renderboost;

/**
 * After every frame LWJGL 2 calls NSOpenGLContext's update. Apple's guide says to do so only when the window changed, and since macOS 10.15 it has to happen on the
 * program's main thread: Lunar's LWJGL goes there and waits, once per frame, while the same thread also delivers the mouse. Here it is left out unless something changed,
 * and done once a second all the same. That is 0.3 ms less in every frame.
 */
public final class MacFrames {
    private static final long SETTLE = 3_000_000_000L, SAFE = 1_000_000_000L;
    /** The tests and the measurement switch it while the game runs. */
    public static volatile boolean lean = MacOptions.on("update");
    private static long made = System.nanoTime(), done;
    private static boolean resized;

    private MacFrames() {}

    /** A new window. */
    public static void window() { made = System.nanoTime(); }

    public static boolean resized(boolean was) {
        resized |= was;
        return was;
    }

    /** Whether LWJGL shall tell OpenGL about the window now. */
    public static boolean update() { return !lean || due(System.nanoTime()); }

    static boolean due(long now) {
        if (!resized && now - made > SETTLE && now - done < SAFE) return false;
        resized = false;
        done = now;
        return true;
    }
}
