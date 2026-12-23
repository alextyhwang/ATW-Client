package com.atw.rebrand.render;

import java.lang.reflect.Field;
import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

/** Called by {@link com.atw.rebrand.hook.FullScreenHook} in the place of Display.setDisplayMode. */
public final class WindowMode {
    private WindowMode() {}

    /** The mode the window gets when it is made anew, which the caller does next. */
    public static void next(DisplayMode mode) throws LWJGLException {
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
}
