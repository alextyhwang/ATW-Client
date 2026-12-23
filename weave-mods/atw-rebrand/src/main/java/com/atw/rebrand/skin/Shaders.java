package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads shader packs and watches over the one in use: a pack that does not work goes off again, and one that takes the
 * whole game down leaves a file behind, so that the next start goes without it. That file, atw-shader-loading, is
 * described in src/core/shaders/shaderfiles.h.
 */
public final class Shaders {
    /** Drawn this long without trouble, a pack counts as good. */
    private static final long PROOF = 3_000_000_000L;
    /** Frames per second below which the page offers something lighter; the launcher's ShaderDesk has the same number. */
    private static final int COMFORTABLE = 50;
    private static final int SECONDS = 10;

    static final ShaderEngine ENGINE = new GameShaders();
    static final ShaderLink LINK = new ShaderLink();

    private static Path mark;
    private static String proven = "", told = "";
    /** Building a pack stops the game for seconds, so the page says so first. Counts those frames. */
    private static ShaderLink.Task next;
    private static int frames;
    private static long since;
    private static int ticks, sum, count;
    static int fps = -1;

    private Shaders() {}

    // ---- The page's wishes ----

    /** Call once in each drawn frame: does what the launcher's part asks the game to do, one thing at a time. Returns what to say meanwhile. */
    static String work() {
        if (next == null) {
            next = LINK.tasks.poll();
            frames = 0;
        } else if (++frames >= 3) {
            ShaderLink.Task now = next;
            next = null;
            if (now.renderer() != null) ENGINE.wantRenderer(now.renderer());
            else load(now.pack(), now.later());
        }
        return next == null || next.pack() == null || next.pack().isEmpty() || next.later() ? "" : "Building the look. This takes a few seconds...";
    }

    static boolean busy() { return next != null || !LINK.tasks.isEmpty(); }

    /** A look can be shown over the player's own world. On 1.8.9 only once the game draws with the driver's OpenGL. */
    static boolean canTry() { return ENGINE.inWorld() && !ENGINE.renderer().equals("zink"); }

    /** Uses a pack now. Called on the game's thread; the game stands still while a pack is built. */
    static void load(String pack, boolean later) {
        forget();
        try {
            if (!later && !pack.isEmpty() && ENGINE.inWorld()) mark(pack);
            ENGINE.use(pack, later);
            if (later || pack.isEmpty()) unmark();
            else if (ENGINE.inWorld() && !ENGINE.works()) off(pack, "it was not drawn");
            ATWRebrand.log("Shaders: " + (pack.isEmpty() ? "off" : pack) + (later ? " from the next start on" : ""));
        } catch (Exception | LinkageError broken) {
            off(pack, broken.toString());
        }
    }

    private static void forget() {
        proven = told = "";
        fps = -1;
        ticks = sum = count = 0;
        since = System.nanoTime();
    }

    private static void off(String pack, String why) {
        ATWRebrand.log("Shaders: " + pack + " does not work: " + why);
        try { ENGINE.use("", false); }
        catch (Exception | LinkageError stuck) { ATWRebrand.log("Shaders could not be turned off: " + stuck); }
        unmark();
        LINK.failed(ENGINE, pack);
        if (ENGINE.inWorld()) ENGINE.say("This look does not work here, so shaders are off again.");
    }

    // ---- Watching ----

    /** Every game tick. */
    public static void tick() {
        if (!ENGINE.present()) return;
        String pack = ENGINE.pack();
        // Also when Iris or OptiFine were asked on their own page.
        if (pack.isEmpty() || !ENGINE.inWorld() || ENGINE.renderer().equals("zink")) {
            if (mark != null) unmark();
            if (pack.isEmpty() || !ENGINE.inWorld()) proven = "";
            return;
        }
        if (!pack.equals(proven)) {
            if (mark == null) { forget(); mark(pack); return; }
            if (++ticks < 20 || System.nanoTime() - since < PROOF) return;
            if (!ENGINE.works()) { off(pack, "it was not drawn"); return; }
            proven = pack;
            ticks = 0;
            unmark();
            return;
        }
        if (++ticks % 20 != 0) return;
        if (!ENGINE.playing()) { sum = count = 0; return; }
        sum += ENGINE.fps();
        if (++count < SECONDS) return;
        fps = sum / count;
        sum = count = 0;
        if (LINK.running()) LINK.fps(fps);
        if (fps >= COMFORTABLE || told.equals(pack)) return;
        told = pack;
        ENGINE.say("This look runs at " + fps + " FPS. The Shaders page has faster settings.");
    }

    private static Path file() { return ENGINE.gameFolder().toPath().resolve("atw-shader-loading"); }

    private static void mark(String pack) {
        since = System.nanoTime();
        if (mark != null) return;
        try {
            Path file = file();
            Files.write(file, (pack + "\n" + plain(pack) + "\n").getBytes(StandardCharsets.UTF_8));
            mark = file;
            Watch.start();
        } catch (IOException unwritable) { ATWRebrand.log("Shaders: no note for the launcher: " + unwritable.getMessage()); }
    }

    private static String plain(String pack) { return pack.replaceFirst("(?i)\\.zip$", "").replace('_', ' '); }

    private static void unmark() {
        try { Files.deleteIfExists(mark != null ? mark : file()); }
        catch (IOException busy) { ATWRebrand.log("Shaders: " + busy.getMessage()); }
        mark = null;
    }

    /** Closing the game while a pack is young is no crash. */
    private static final class Watch {
        private static boolean started;

        static void start() {
            if (started) return;
            started = true;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> { if (mark != null && ENGINE.leaving()) unmark(); }, "ATW shaders"));
        }
    }
}
