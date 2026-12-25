package com.atw.rebrand.render;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

/**
 * 1.8.9 in the real pixels of a Retina screen. LWJGL 2 has a switch for it, but Lunar's LWJGL for Apple Silicon leaves the window in points whatever the switch
 * says, so our own library asks macOS for the pixels. LWJGL then goes on counting its size and the mouse in points, of which there are half as many each way. {@link com.atw.rebrand.hook.RetinaHook} puts this between, inside LWJGL, so that the game, Lunar and our pages see one window that
 * simply has more pixels. How far the mouse moved while it is caught stays as macOS says it: looking around feels the same.
 *
 * macOS tells the scale and the mouse on a thread of its own, while the game's may hold LWJGL's lock and wait for it. So nothing here asks Display from there.
 */
public final class Retina {
    static final String LWJGL = "org.lwjgl.opengl.Display.enableHighDPI";
    /** For tests without a Mac: the window claims this many pixels per point. Only what the game keeps in its own picture is right then. */
    private static final float PRETENDED = number(System.getProperty("atw.retina.pretend"));
    private static final boolean ON = on(System.getProperty("atw.retina"), System.getProperty("os.name", ""), PRETENDED);

    /** -Datw.pointScale=2: the menus as on such a screen, in any window. For pictures and tests. */
    private static final float TOLD = Float.parseFloat(System.getProperty("atw.pointScale", "0"));
    /** Whether the window really has the pixels ({@link #opened}). Until then everything stays in points. */
    private static volatile boolean sharp = PRETENDED > 1;
    /** What macOS says about the screen the window is on. */
    private static volatile float screen = PRETENDED;
    /** LWJGL's own full screen, whose size and mouse are in the pixels of its mode already. */
    private static volatile boolean full;
    /** Pixels per point in that full screen. */
    private static volatile float filled = 1;
    private static volatile boolean changed;

    private Retina() {}

    private static float number(String text) {
        try { return text == null ? 1 : Math.max(1, Math.min(4, Float.parseFloat(text))); }
        catch (NumberFormatException other) { return 1; }
    }

    /** -Datw.retina=false leaves everything as LWJGL has it. */
    static boolean on(String wanted, String system, float pretended) { return !"false".equals(wanted) && (system.startsWith("Mac") || pretended > 1); }

    /** Whether this system's window is for us. The hook asks before it changes anything. */
    public static boolean on() { return ON; }

    public static boolean pretended() { return PRETENDED > 1; }

    // ---- Called from LWJGL's window ----

    /** Before a window is made. */
    public static void window() {
        if (System.getProperty(LWJGL) == null) System.setProperty(LWJGL, "true");
        full = Display.isFullscreen();
        DisplayMode mode = Display.getDisplayMode(), desktop = Display.getDesktopDisplayMode();
        filled = full && sharp && mode.getWidth() > desktop.getWidth() && mode.getWidth() == Math.round(desktop.getWidth() * screen) ? screen : 1;
        changed = true;
    }

    /** The window is there. Gives it all pixels of its screen; where that does not work, it stays as it was. */
    public static void opened() {
        if (pretended()) return;
        int percent = 0;
        try { if (MacLibrary.ready()) { renew(); percent = sharpen(); } }
        catch (LinkageError older) { System.out.println("[ATW Rebrand] Our library for the Mac is an older one"); }
        sharp = percent >= 100;
        if (sharp) screen = percent / 100f;
        changed = true;
        System.out.println("[ATW Rebrand] " + (sharp ? "Pixels per point: " + screen : "The window stays in points"));
        com.atw.rebrand.skin.Show.listen();
    }

    /** Pixels per point of the window in percent, 0 if there is none. From src/mac/scroll.mm. */
    private static native int sharpen();

    /** Has macOS renew what the window draws on after its size changed, now that nothing is drawn. Costs nothing without a change. */
    private static native void renew();

    /** Where a window goes, in points. Lunar works it out from the last window's size, which would now be too far. */
    public static int place(int at, int size, boolean across) {
        DisplayMode desktop = Display.getDesktopDisplayMode();
        return Math.max(0, Math.min(at, (across ? desktop.getWidth() : desktop.getHeight()) - size));
    }

    /** From macOS: the window is on a screen with this many pixels per point. */
    public static void screen(float scale) {
        if (scale < 1 || scale == screen) return;
        screen = scale;
        changed = true;
    }

    /** A new scale is a new size too, and so is a new window: LWJGL starts it with the size in points. Asked once for every picture, on the game's thread, after it was handed over. */
    public static boolean resized(boolean dragged) {
        if (sharp && !pretended()) renew();
        boolean ours = changed;
        changed = false;
        return dragged || ours;
    }

    private static float windowed() { return full || !sharp ? 1 : screen; }

    /** The window's size in pixels. */
    public static int pixels(int points) { return Math.round(points * windowed()); }

    /** A place of the mouse in pixels. */
    public static float mouse(float points) { return points * windowed(); }

    /** The same back, for moving the mouse. */
    public static int point(int pixels) { return Math.round(pixels / windowed()); }

    /** Pixels per point of what is on the screen now. LWJGL's getPixelScaleFactor, which says 1 in its full screen. */
    public static float scale() { return TOLD > 0 ? TOLD : ON && sharp ? full ? filled : screen : 1; }

    /** The modes for full screen, and one with all pixels of the screen, which macOS does not list. LWJGL never changes the screen's own mode, only how large its picture is. */
    public static DisplayMode[] modes(DisplayMode[] listed) {
        DisplayMode sharp = sharp(Display.getDesktopDisplayMode());
        if (sharp == Display.getDesktopDisplayMode() || Arrays.asList(listed).contains(sharp)) return listed;
        DisplayMode[] all = Arrays.copyOf(listed, listed.length + 1);
        all[listed.length] = sharp;
        return all;
    }

    // ---- Called from the game ----

    /** The desktop's mode with all its pixels; every other mode is left alone. */
    public static DisplayMode sharp(DisplayMode mode) {
        DisplayMode desktop = Display.getDesktopDisplayMode();
        if (!ON || !sharp || pretended() || screen <= 1 || mode == null || desktop == null || mode.getWidth() != desktop.getWidth() || mode.getHeight() != desktop.getHeight()) return mode;
        return mode(Math.round(desktop.getWidth() * screen), Math.round(desktop.getHeight() * screen), desktop);
    }

    private static DisplayMode mode(int width, int height, DisplayMode like) {
        try {
            Constructor<DisplayMode> make = DisplayMode.class.getDeclaredConstructor(int.class, int.class, int.class, int.class);
            make.setAccessible(true);
            return make.newInstance(width, height, like.getBitsPerPixel(), like.getFrequency());
        } catch (ReflectiveOperationException | RuntimeException other) { return like; }
    }

    /** Right after the game made its window. It goes on with the size it asked for, in points, and would make its first pictures that small. */
    public static void made(net.minecraft.client.Minecraft game) {
        if (!Display.isCreated()) return;
        game.displayWidth = Math.max(1, Display.getWidth());
        game.displayHeight = Math.max(1, Display.getHeight());
    }

    /** Lunar's borderless window is full screen to the game and a window to LWJGL. Its size changes as a window's does. */
    public static boolean fullscreen(boolean game) { return game && Display.isFullscreen(); }

    /** Minecraft's own choice of a GUI scale, made as if the window had points for pixels, so that menus and HUD keep their size and place. 0: nothing to change. */
    public static int gui(int width, int height, int wanted, boolean even) { return gui(width, height, wanted, even, scale()); }

    /** What Lunar's own copy of that rule has to want to come to the same scale. */
    public static int lunar(int wanted) {
        net.minecraft.client.Minecraft game = net.minecraft.client.Minecraft.getMinecraft();
        int ours = gui(game.displayWidth, game.displayHeight, wanted, game.isUnicode());
        return ours == 0 ? wanted : ours;
    }

    static int gui(int width, int height, int wanted, boolean even, float scale) {
        int times = Math.round(scale);
        if (times <= 1) return 0;
        int size = 1, most = wanted == 0 ? 1000 : wanted;
        while (size < most && width / times / (size + 1) >= 320 && height / times / (size + 1) >= 240) size++;
        if (even && size % 2 != 0 && size != 1) size--;
        return size * times;
    }

    /** From pixels to what the player calls the window's size, and from our GUI scale to the one Lunar's table knows. */
    public static int points(int pixels) { return Math.round(pixels / scale()); }

    /** A line of two pixels would be half as thick. */
    public static float line(float width) { return width * scale(); }
}
