package com.atw.optimalzone.render;

/** Called on the client thread. Do not resolve game classes during hook installation. */
public final class MinimapFrames {
    private static Runnable renderer;
    private static boolean active;

    private MinimapFrames() {}

    public static void register(Runnable draw) {
        renderer = draw;
    }

    public static void begin() {
        // The very first HUD refresh must also omit the map or it will cache a second copy.
        active = true;
    }

    public static boolean active() {
        return active;
    }

    public static void draw() {
        if (renderer != null) renderer.run();
    }
}
