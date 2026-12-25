package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.render.MacLibrary;

/** What macOS itself says about scrolling, from our small library (src/mac/scroll.mm). LWJGL 2 keeps neither the kind nor the momentum. Each number is what came since it was last asked. */
final class MacScroll {
    private static Boolean ready;

    private MacScroll() {}

    static boolean ready() {
        if (ready == null) {
            ready = false;
            try {
                if (MacLibrary.ready()) {
                    start();
                    ready = true;
                }
            } catch (RuntimeException | LinkageError error) { ATWRebrand.log("Scrolling as LWJGL reports it: " + error); }
        }
        return ready;
    }

    private static native void start();

    /** Points the fingers moved. */
    static native double finger();

    /** Points the movement ran on after them. */
    static native double momentum();

    /** Lines of a mouse with notches. */
    static native double lines();
}
