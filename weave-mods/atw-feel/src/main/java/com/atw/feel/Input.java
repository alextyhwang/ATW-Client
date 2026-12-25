package com.atw.feel;

import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * With an FPS limit Minecraft reads the mouse and the keyboard, sleeps, and then uses what it read before the sleep. This reads once more after it,
 * so that a limit costs a click nothing. Newer versions read there too.
 */
public final class Input {
    private static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");
    private static long read;
    /** For the tests: how often the second reading was needed. */
    public static long again;

    private Input() {}

    /** After Display.update, which reads the input at its end. */
    public static void updated() {
        read = System.nanoTime();
        Press.sample();
    }

    /** The first thing of a frame. */
    public static void frame() {
        if (!Feel.on("input") || System.nanoTime() - read < 500_000L) return;
        try {
            if (!Display.isCreated() || !Mouse.isCreated() || Minecraft.getMinecraft().thePlayer == null) return;
            // macOS puts the mouse and the keyboard into LWJGL's queues by itself, on its own thread. Asking LWJGL for messages there would
            // instead make OpenGL look at the window again, for which the game waits until that very thread has time.
            if (MAC) {
                Mouse.poll();
                if (Keyboard.isCreated()) Keyboard.poll();
            } else Display.processMessages();
            again++;
            Press.sample();
        } catch (Throwable error) { Feel.failed("input", error); }
    }
}
