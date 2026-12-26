package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.io.IOException;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;

/**
 * The game's side of the launch animation. The launcher covers the screen until the main
 * menu can be seen, because Minecraft loads in a small window and only then fills the
 * screen. The two leave each other small files in the folder named by atw.show
 * (src/launch/launchshow.h). Without it nothing waits.
 */
public final class Show {
    private static final Path FOLDER = folder();
    /** Windows' animation setting, passed on by the launcher. */
    static final boolean CALM = Boolean.getBoolean("atw.calm");
    private static final long SETTLE = 1_500_000_000L, UNCOVER = 9_000_000_000L, LOADS = 600_000_000_000L, LOOK = 25_000_000L;
    private static float base = -1, told = -1;
    private static long since, drawn;
    private static int frames;
    private static String said = "";
    private static boolean joins, decided, listens;

    private Show() {}

    private static Path folder() {
        String folder = System.getProperty("atw.show");
        return folder == null || !Files.isDirectory(Path.of(folder)) ? null : Path.of(folder);
    }

    static boolean present() { return FOLDER != null; }

    /** How full the launcher's bar already is; ours goes on from there. */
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

    /** Tells the launcher how far the game is and with what. */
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
            boolean small = Minecraft.getMinecraft().gameSettings.fullScreen && !com.atw.rebrand.render.WindowMode.waits() && com.atw.rebrand.render.Retina.points(Display.getWidth()) < Display.getDesktopDisplayMode().getWidth();
            if (frames < 3 || small && now - since < SETTLE) return false;
            drawn = now;
            decide();
            if (!joins) tell("drawn", "");
        }
        return told("gone") || now - drawn > UNCOVER;
    }

    /**
     * Space in the launcher: a server comes in the place of the menu, and the launcher stays until it can be seen. Its camera still lands for seconds when the menu is there, and a
     * yes from those seconds counts as well: so this looks until the launcher is gone. What came of it is one line in the log.
     */
    private static void decide() {
        if (decided) return;
        boolean asked = wants("join"), over = told("gone") || System.nanoTime() - drawn > UNCOVER;
        if (!asked && !over) return;
        decided = true;
        joins = asked && !over && Join.begin();
        if (joins) Reveal.skip();
        ATWRebrand.log("Hypixel from the loading screen: " + (asked ? "asked" : told("join") ? "taken back" : "not asked") + ", " + Join.account() + ", "
                + (joins ? "joining" : "menu") + String.format(java.util.Locale.ROOT, ", %.1f s after the menu was drawn", (System.nanoTime() - drawn) / 1e9));
    }

    public static void tick() {
        if (drawn != 0 && FOLDER != null) decide();
        if (joins) joins = Join.goOn();
        // A server from the settings comes in the place of our menu: the launcher's picture must not stay over it.
        Minecraft mc = Minecraft.getMinecraft();
        if (drawn == 0 && FOLDER != null && (mc.theWorld != null || mc.currentScreen instanceof net.minecraft.client.multiplayer.GuiConnecting || mc.currentScreen instanceof net.minecraft.client.gui.GuiDisconnected)) uncovered();
    }

    /**
     * As soon as the game has its window. The launcher offers Space, but on a Mac no program hears of the keys in another's window. So the game counts them for it, on a thread of its own:
     * the game's is busy loading.
     */
    public static void listen() {
        if (listens || !told("online") || !MacScroll.ready()) return;
        listens = true;
        Thread thread = new Thread(() -> {
            int pressed = 0;
            try {
                for (long since = System.nanoTime(); !told("gone") && System.nanoTime() - since < LOADS; Thread.sleep(20)) {
                    int more = MacScroll.spaces();
                    if (more > 0) tell("space", String.valueOf(pressed += more));
                }
            } catch (InterruptedException | UnsatisfiedLinkError older) {
                // Then only a press before the game's window is there counts.
            }
        }, "ATW Space");
        thread.setDaemon(true);
        thread.start();
    }

    static void tell(String name, String text) {
        try { Files.writeString(FOLDER.resolve(name), text); }
        catch (IOException ignored) { /* The launcher stops waiting on its own. */ }
    }

    /** The player's answer in a file that the launcher writes anew with each change. */
    static boolean wants(String name) {
        if (!told(name)) return false;
        try { return Files.readString(FOLDER.resolve(name)).trim().equals("1"); }
        catch (IOException gone) { return false; }
    }

    private static long looked;
    private static boolean gone;

    /**
     * Pictures a second that are enough while the launcher still flies over our menu: a few. In full screen on a Mac the game else takes the chip for pictures that nobody sees, and the
     * camera stutters. Asked with every frame, so it looks for the launcher's file only now and then.
     */
    static int frames(int limit) {
        if (FOLDER == null || drawn == 0 || gone) return limit;
        long now = System.nanoTime();
        if (now - looked > LOOK) { looked = now; gone = told("gone") || now - drawn > UNCOVER; }
        return gone ? limit : Math.min(limit, 12);
    }

    static boolean told(String name) { return FOLDER != null && Files.exists(FOLDER.resolve(name)); }
}
