package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;
import com.atw.modern.old.Display;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The game's side of the launch animation, with the same small files as on 1.8.9 (src/launch/launchshow.h). */
public final class Show {
    private static final Path FOLDER = folder();
    static final boolean CALM = Boolean.getBoolean("atw.calm");
    private static final long SETTLE = 1_500_000_000L, UNCOVER = 9_000_000_000L, LOOK = 25_000_000L;
    private static float base = -1, told = -1;
    private static long since, drawn;
    private static int frames;
    private static String said = "";

    private Show() {}

    private static Path folder() {
        String folder = System.getProperty("atw.show");
        return folder == null || !Files.isDirectory(Path.of(folder)) ? null : Path.of(folder);
    }

    static boolean present() { return FOLDER != null; }

    /** The launcher's window is still in front, so nobody sees what is drawn here. */
    static boolean covered() { return FOLDER != null && !told("gone"); }

    static float base() {
        if (base >= 0) return base;
        base = 0;
        if (FOLDER != null) try {
            base = Math.max(0, Math.min(0.95f, Float.parseFloat(Files.readString(FOLDER.resolve("progress")).trim())));
        } catch (IOException | NumberFormatException noBar) {
            // Start at the beginning.
        }
        return base;
    }

    /** What the loading screen says without the launcher's window. */
    static final String PLAIN = "Loading";
    private static final long AGAIN = 100_000_000L;
    private static String line = PLAIN;
    private static float bar;
    private static long read;

    /** The words above the launcher's bar: a line about ATW, or why this start takes long (src/launch/startlines.cpp). Ours are the same, so nothing changes when its window goes. */
    static String line() { ask(); return line; }

    /** How full the launcher's bar is now. */
    static float bar() { ask(); return bar; }

    private static void ask() {
        long now = System.nanoTime();
        if (FOLDER == null || read != 0 && now - read < AGAIN) return;
        read = now;
        try {
            String words = Files.readString(FOLDER.resolve("line")).trim();
            line = Type.canDraw(words) ? words : PLAIN;
        } catch (IOException none) { /* As before. */ }
        try { bar = Math.max(bar, Math.min(1, Float.parseFloat(Files.readString(FOLDER.resolve("progress")).trim()))); }
        catch (IOException | NumberFormatException none) { /* As before. */ }
    }

    static void loading(float done, String what) {
        if (FOLDER == null || done - told < 0.004f && told >= 0 && what.equals(said)) return;
        told = done;
        said = what;
        tell("at", done + " " + what);
    }

    /** False while the launcher still covers the menu. Its camera flies the last stretch first; after nine seconds nobody waits for it any more. */
    static boolean uncovered() {
        if (FOLDER == null) return true;
        long now = System.nanoTime();
        if (frames++ == 0) { since = now; return false; }
        if (drawn == 0) {
            boolean small = Mc.fullScreenPending();
            if (frames < 3 || small && now - since < SETTLE) return false;
            drawn = now;
            tell("drawn", "");
        }
        return told("gone") || now - drawn > UNCOVER;
    }

    /** Another page than our menu is on the screen. Asked every tick. */
    public static void other() { if (FOLDER != null && drawn == 0) uncovered(); }

    static void tell(String name, String text) {
        try { Files.writeString(FOLDER.resolve(name), text); }
        catch (IOException ignored) { /* The launcher stops waiting on its own. */ }
    }

    private static long looked;
    private static boolean gone;

    /**
     * Pictures a second that are enough while the launcher still flies over our menu: a few. In full screen on a Mac the game else takes the chip for pictures that nobody sees, and the
     * camera stutters. Asked with every frame, so it looks for the launcher's file only now and then.
     */
    public static int frames(int limit) {
        if (FOLDER == null || drawn == 0 || gone) return limit;
        long now = System.nanoTime();
        if (now - looked > LOOK) { looked = now; gone = told("gone") || now - drawn > UNCOVER; }
        return gone ? limit : Math.min(limit, 12);
    }

    static boolean told(String name) { return FOLDER != null && Files.exists(FOLDER.resolve(name)); }

    // ---- Leaving ----

    private static final long GIVE_UP = 900_000_000L;
    private static long leftAt;

    /** Quit, or the window's X. The launcher keeps the last picture and fades it; then the game ends. */
    public static void leave() {
        if (!present()) { Mc.mc().stop(); return; }
        if (leftAt == 0) { leftAt = System.nanoTime(); tell("quit", ""); }
    }

    /** Asked every tick. */
    public static void tick() {
        if (leftAt == 0 || !told("over") && System.nanoTime() - leftAt < GIVE_UP) return;
        leftAt = Long.MAX_VALUE / 2;
        Mc.mc().stop();
    }
}
