package com.atw.rebrand.skin;

import java.util.function.IntConsumer;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * The wheel of 1.8.9, read once a frame. The game itself hands it out twenty times a second, which no list can follow smoothly.
 * On the Mac {@link MacScroll} tells fingers from a mouse; without it a tenth of a line is one point, which holds for fingers.
 */
public final class Turns {
    private static final long GONE = 300_000_000L;
    private static final boolean MAC = TextKeys.MAC;
    private static long frame = System.nanoTime() - GONE, heard = frame;

    private Turns() {}

    /** Once in each frame of a window with a list. */
    static void frame(IntConsumer page) {
        long now = System.nanoTime();
        // What was turned before the window opened is not meant for it.
        boolean fresh = now - frame > GONE;
        frame = now;
        int units = Mouse.getDWheel();
        if (MAC && MacScroll.ready()) {
            double finger = MacScroll.finger(), after = MacScroll.momentum(), lines = MacScroll.lines();
            if (fresh) return;
            if (finger != 0 || after != 0 || lines != 0) heard = now;
            Wheel.pixels(finger * Display.getPixelScaleFactor(), false, page);
            Wheel.pixels(after * Display.getPixelScaleFactor(), true, page);
            Wheel.lines(lines, page);
        } else if (units != 0 && !fresh) {
            heard = now;
            send(units, page);
        }
    }

    /** What the game hands out, for a window that has no frames of ours, or if somebody else empties the wheel first. */
    static void event(int units, IntConsumer page) {
        if (units != 0 && System.nanoTime() - heard > GONE) send(units, page);
    }

    static void send(int units, IntConsumer page) {
        if (MAC) Wheel.pixels(units / 12.0 * Display.getPixelScaleFactor(), false, page);
        else Wheel.units(units, page);
    }

    // ---- Minecraft's own lists ----

    private static Object list;
    private static float left;
    private static long moved = System.nanoTime();

    /** The new position of a world, server or pack list, in interface units. slot is the height of a row, half of which is a notch. */
    public static float list(Object shown, float at, int slot) {
        long now = System.nanoTime();
        if (list != shown) { list = shown; left = 0; frame = now - 2 * GONE; }
        float[] to = {at};
        float unit = new net.minecraft.client.gui.ScaledResolution(net.minecraft.client.Minecraft.getMinecraft()).getScaleFactor();
        Paint.measure();
        frame(amount -> {
            if (Wheel.follows()) to[0] -= Wheel.distance(shown) * Paint.s / unit;
            else {
                if (left * amount > 0) left = 0;
                left -= amount / (float) Wheel.NOTCH * slot / 2;
            }
        });
        float step = Math.abs(left) < 0.2f ? left : left * (1 - (float) Math.exp(-(now - moved) / 45_000_000.0));
        moved = now;
        left -= step;
        if (left != 0) Wheel.keep();
        return to[0] + step;
    }

    /** The game draws rows at whole interface units, which are several pixels. This is the rest of the way, in whole pixels. */
    static float rest(float at) {
        float unit = new net.minecraft.client.gui.ScaledResolution(net.minecraft.client.Minecraft.getMinecraft()).getScaleFactor();
        return -Math.round((at - (int) at) * unit) / unit;
    }

    /** Around the rows of a list. */
    public static void shift(float at) {
        net.minecraft.client.renderer.GlStateManager.pushMatrix();
        net.minecraft.client.renderer.GlStateManager.translate(0, rest(at), 0);
    }

    public static void back() { net.minecraft.client.renderer.GlStateManager.popMatrix(); }

    /** In place of the game's own look at the wheel. */
    public static int none() { return 0; }

    /** For {@link Wheel#frames}. */
    public static int frames(int limit) {
        net.minecraft.client.Minecraft game = net.minecraft.client.Minecraft.getMinecraft();
        if (game.theWorld != null || !Wheel.lively()) return limit;
        return Math.max(limit, Math.min(game.gameSettings.limitFramerate, Wheel.frames(limit, Display.getDisplayMode().getFrequency())));
    }
}
