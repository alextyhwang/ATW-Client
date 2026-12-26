//#only MC < 12005
package com.atw.modern.game;

import com.atw.modern.Atw;
import net.minecraft.client.Minecraft;

/**
 * When the map is drawn on versions that have no method for all that lies over the eyes: after the spyglass or the vignette, whichever comes last in
 * this frame, or right before the HUD when there is neither.
 */
public final class MapTurn {
    private static Canvas canvas;
    private static float partial;
    private static boolean waiting, alone;

    private MapTurn() {}

    public static void begin(Canvas now, float time) {
        // Something else leaves out what the last frame waited for.
        if (waiting) alone = true;
        canvas = now;
        partial = time;
        waiting = true;
        if (alone || !scoping() && !Minecraft.useFancyGraphics()) draw();
    }

    public static void after(boolean spyglass) {
        if (waiting && (spyglass || !scoping())) draw();
    }

    private static void draw() {
        waiting = false;
        Atw.fresh(canvas, partial);
    }

    private static boolean scoping() {
        //#if MC >= 11700
        Minecraft mc = Mc.mc();
        return mc.player != null && mc.player.isScoping() && mc.options.getCameraType().isFirstPerson();
        //#else
        return false;
        //#endif
    }
}
