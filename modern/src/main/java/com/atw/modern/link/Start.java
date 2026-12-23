package com.atw.modern.link;

import com.atw.modern.game.Mc;
import com.atw.modern.menu.AtwScreen;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Tells the class cache in Lunar's boot code (modern/start) how the start went. Without it there is nobody to tell. */
public final class Start {
    private static final MethodHandle MENU = find("menu", MethodType.methodType(void.class)),
        PLAYING = find("playing", MethodType.methodType(void.class, boolean.class));
    private static boolean told, playing;

    private Start() {}

    private static MethodHandle find(String name, MethodType type) {
        try {
            return MethodHandles.publicLookup().findStatic(Class.forName("net.fabricmc.loader.atw.ClassCache"), name, type);
        } catch (ReflectiveOperationException | LinkageError none) {
            return null;
        }
    }

    /** Every tick. A start that joins a server has no menu, and went just as well. */
    public static void tick() {
        if (MENU == null || PLAYING == null) return;
        boolean now = Mc.mc().level != null;
        try {
            if (!told && (now || Mc.screen() instanceof AtwScreen)) {
                told = true;
                MENU.invokeExact();
            }
            if (now != playing) {
                playing = now;
                PLAYING.invokeExact(now);
            }
        } catch (Throwable impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
