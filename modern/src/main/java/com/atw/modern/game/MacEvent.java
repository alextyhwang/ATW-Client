package com.atw.modern.game;

import com.atw.modern.Atw;
import org.lwjgl.system.JNI;
import org.lwjgl.system.macosx.ObjCRuntime;

/**
 * What macOS says about the turn being handed out: fingers on a trackpad or a mouse with notches. Neither GLFW nor SDL passes that on, but the
 * event is still the one the program is busy with. LWJGL can ask Objective-C, so this needs no library of ours.
 */
record MacEvent(boolean fingers, boolean momentum) {
    private static final int SCROLLING = 22;
    private static boolean off = !System.getProperty("os.name", "").startsWith("Mac");
    private static boolean old;
    private static long send, program, current, type, exact, after;
    private static MacEvent last;
    /** For tests on other systems. */
    static MacEvent pretended;
    private static long asked;

    static MacEvent now() {
        if (pretended != null || off) return pretended;
        try {
            if (send == 0) start();
            long event = ask(program, current);
            // SDL hands out events later than macOS, and another one may have come since.
            if (event == 0 || ask(event, type) != SCROLLING) return System.nanoTime() - asked < 500_000_000L ? last : null;
            asked = System.nanoTime();
            return last = new MacEvent(is(event, exact), ask(event, after) != 0);
        } catch (RuntimeException | LinkageError error) {
            off = true;
            Atw.log("macOS does not say how it scrolls: " + error);
            return null;
        }
    }

    private static void start() {
        old = org.lwjgl.Version.getVersion().startsWith("3.2.1");
        long found = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
        current = ObjCRuntime.sel_getUid("currentEvent");
        type = ObjCRuntime.sel_getUid("type");
        exact = ObjCRuntime.sel_getUid("hasPreciseScrollingDeltas");
        after = ObjCRuntime.sel_getUid("momentumPhase");
        send = found;
        program = ask(ObjCRuntime.objc_getClass("NSApplication"), ObjCRuntime.sel_getUid("sharedApplication"));
        if (found == 0 || program == 0) throw new IllegalStateException("no program");
    }

    /** LWJGL 3.2.1 names the function first, all later ones last. */
    private static long ask(long target, long question) { return old ? JNI.invokePPP(send, target, question) : JNI.invokePPP(target, question, send); }

    private static boolean is(long target, long question) { return old ? JNI.invokePPZ(send, target, question) : JNI.invokePPZ(target, question, send); }
}
