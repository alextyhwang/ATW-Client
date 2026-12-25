package com.atw.rebrand.render;

import java.lang.reflect.Field;
import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

/** Called by {@link com.atw.rebrand.hook.FullScreenHook} in the place of Display.setDisplayMode. */
public final class WindowMode {
    private static boolean waits;

    private WindowMode() {}

    /**
     * At the end of loading, in the place of toggleFullscreen. On the Mac it waits until the game's own window has the keyboard: full screen lies over everything, and the player may be in
     * another program. Nor while the launcher still has it: the window then fills the screen, but the game goes on drawing the size it had before.
     */
    public static void start(net.minecraft.client.Minecraft game) {
        waits = !there();
        if (waits) System.out.println("[ATW Rebrand] Full screen waits until this window has the keyboard");
        else game.toggleFullscreen();
    }

    /** Once a tick. */
    public static void tick() {
        if (!waits || !there()) return;
        waits = false;
        net.minecraft.client.Minecraft game = net.minecraft.client.Minecraft.getMinecraft();
        if (!game.isFullScreen()) game.toggleFullscreen();
    }

    private static boolean there() {
        return !System.getProperty("os.name", "").startsWith("Mac") || Display.isActive();
    }

    /** Full screen is wanted and comes later: nobody has to wait for the large window before the menu. */
    public static boolean waits() { return waits; }

    /** The mode the window gets when it is made anew, which the caller does next. */
    public static void next(DisplayMode mode) throws LWJGLException {
        mode = Retina.sharp(mode);
        if (mode != null && Display.isCreated() && !Display.isFullscreen()) try {
            Field current = Display.class.getDeclaredField("current_mode");
            current.setAccessible(true);
            current.set(null, mode);
            return;
        } catch (ReflectiveOperationException | RuntimeException other) {
            // Another LWJGL: its own way, window and all.
        }
        Display.setDisplayMode(mode);
    }

    /** Another resolution in full screen. When the system refuses it the window is still there, and OptiFine goes back to the desktop's own. */
    public static void resolution(DisplayMode mode) throws LWJGLException {
        // Lunar's borderless window is as large as the desktop.
        if (Boolean.getBoolean("org.lwjgl.opengl.Window.undecorated")) return;
        // OptiFine asks for the desktop's size, which on a Retina screen is not all of its pixels.
        if (Retina.sharp(mode) != mode && Retina.sharp(mode).equals(Display.getDisplayMode())) return;
        try {
            Field system = Display.class.getDeclaredField("display_impl");
            system.setAccessible(true);
            java.lang.reflect.Method ask = Class.forName("org.lwjgl.opengl.DisplayImplementation").getDeclaredMethod("switchDisplayMode", DisplayMode.class);
            ask.setAccessible(true);
            ask.invoke(system.get(null), mode);
        } catch (java.lang.reflect.InvocationTargetException refused) {
            throw new LWJGLException("The screen refuses " + mode, refused.getCause());
        } catch (ReflectiveOperationException | RuntimeException other) {
            throw new LWJGLException("Nobody can say whether the screen takes " + mode, other);
        }
        Display.setDisplayMode(mode);
    }
}
