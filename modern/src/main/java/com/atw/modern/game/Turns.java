package com.atw.modern.game;

import com.atw.modern.Atw;
import com.atw.rebrand.skin.Wheel;
import java.util.function.IntConsumer;

/** The wheel as the system sent it. The game multiplies it by the player's sensitivity, or makes whole steps of it, before a screen hears of it. */
public final class Turns {
    private static boolean here, fingers, momentum, known;
    private static double turned;

    private Turns() {}

    /** Before the game looks at a turn. up is in notches. */
    public static void arrive(double up) {
        here = true;
        turned = up;
        MacEvent event = MacEvent.now();
        known = event != null;
        fingers = known && event.fingers();
        momentum = known && event.momentum();
    }

    public static void gone() { here = false; }

    /** Tells a page. by is what the game made of the turn, for one that came from nowhere, as in tests. */
    public static void tell(double by, IntConsumer page) {
        if (!here) Wheel.units(by * Wheel.NOTCH, page);
        // A tenth of a line is one point there, in GLFW as in SDL.
        else if (fingers) Wheel.pixels(turned * 10 * pixels(), momentum, page);
        else if (known) Wheel.lines(turned, page);
        else Wheel.units(turned * Wheel.NOTCH, page);
    }

    /** Real pixels in one of the system's points. */
    private static double pixels() {
        com.mojang.blaze3d.platform.Window window = Mc.mc().getWindow();
        return (double) window.getWidth() / Math.max(1, window.getScreenWidth());
    }

    /** Where one of the game's lists goes, in interface units, or NaN for a notch, which it handles itself. */
    public static double list(Object list, double at) {
        double[] to = {Double.NaN};
        if (here) Atw.guard("Lists", () -> tell(0, amount -> {
            float way = Wheel.real(list);
            if (!Float.isNaN(way)) to[0] = at - way / Canvas.scale();
        }));
        return to[0];
    }

    /** The game draws rows at whole interface units, which are several pixels. This is the rest of the way, in whole pixels. */
    public static float rest(double at) {
        double scale = Canvas.scale();
        return (float) (-Math.round((at - (int) at) * scale) / scale);
    }

    private static int screen() {
        //#if MC >= 260300
        com.mojang.blaze3d.platform.Monitor monitor = Mc.mc().getWindow().findBestMonitor();
        return monitor == null ? 0 : Math.round(monitor.currentMode().getRefreshRate());
        //#else
        return Mc.mc().getWindow().getRefreshRate();
        //#endif
    }

    /** own is the player's limit. */
    public static int frames(int limit, int own) {
        if (Mc.mc().level != null) return limit;
        if (com.atw.rebrand.skin.Show.frames(limit) < limit) return com.atw.rebrand.skin.Show.frames(limit);
        if (!Wheel.lively()) return limit;
        return Math.max(limit, Math.min(own, Wheel.frames(limit, screen())));
    }
}
