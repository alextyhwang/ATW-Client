package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.lwjgl.input.Mouse;

/**
 * What macOS itself says about scrolling, from our small library (src/mac/scroll.mm). LWJGL 2 keeps neither the kind nor the momentum. Each number is what
 * came since it was last asked. The library also keeps a left click one while Control, which sprints, is held.
 */
public final class MacScroll {
    private static Boolean ready;
    private static boolean played, old;

    private MacScroll() {}

    /** Once a tick: the library has to know whether the game has the mouse. In menus Control and a click stay a right click. */
    public static void tick() {
        if (!TextKeys.MAC || old) return;
        boolean now = Mouse.isCreated() && Mouse.isGrabbed();
        if (now == played || !ready()) return;
        try {
            playing(now);
            played = now;
        } catch (UnsatisfiedLinkError older) { old = true; }
    }

    static boolean ready() {
        if (ready == null) {
            ready = false;
            String explicit = System.getProperty("atw.scroll");
            Path file = explicit != null ? Paths.get(explicit) : Paths.get(System.getProperty("user.home"), "..", "..", "runtime", "libatw-scroll.dylib").normalize();
            try {
                if (Files.isRegularFile(file)) {
                    System.load(file.toAbsolutePath().toString());
                    start();
                    ready = true;
                }
            } catch (RuntimeException | LinkageError error) { ATWRebrand.log("Scrolling as LWJGL reports it: " + error); }
        }
        return ready;
    }

    private static native void start();

    private static native void playing(boolean on);

    /** Points the fingers moved. */
    static native double finger();

    /** Points the movement ran on after them. */
    static native double momentum();

    /** Lines of a mouse with notches. */
    static native double lines();
}
