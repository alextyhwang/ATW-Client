package com.atw.rebrand.skin;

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
    private static final long SETTLE = 1_500_000_000L, UNCOVER = 9_000_000_000L, LOOK = 25_000_000L;
    private static float base = -1, told = -1;
    private static long since, drawn;
    private static int frames;
    private static String said = "";
    private static boolean joins;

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

    /** Passes the bar and what is loading on to the launcher. */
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
            boolean small = Minecraft.getMinecraft().gameSettings.fullScreen && com.atw.rebrand.render.Retina.points(Display.getWidth()) < Display.getDesktopDisplayMode().getWidth();
            if (frames < 3 || small && now - since < SETTLE) return false;
            drawn = now;
            // Space in the launcher: a server comes in the place of the menu, and the launcher stays until it can be seen.
            joins = wants("join") && !told("gone") && Join.begin();
            if (joins) Reveal.skip();
            else tell("drawn", "");
        }
        return told("gone") || now - drawn > UNCOVER;
    }

    public static void tick() {
        if (joins) joins = Join.goOn();
        // A server from the settings comes in the place of our menu: the launcher's picture must not stay over it.
        Minecraft mc = Minecraft.getMinecraft();
        if (drawn == 0 && FOLDER != null && (mc.theWorld != null || mc.currentScreen instanceof net.minecraft.client.multiplayer.GuiConnecting || mc.currentScreen instanceof net.minecraft.client.gui.GuiDisconnected)) uncovered();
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
