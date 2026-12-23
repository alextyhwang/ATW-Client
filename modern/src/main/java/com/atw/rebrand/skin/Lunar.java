package com.atw.rebrand.skin;

import com.atw.modern.game.Canvas;
import com.atw.modern.old.Display;
import com.atw.modern.old.Minecraft;
import com.atw.rebrand.hook.LunarNames;

/** The two clip calls the shared {@link Page} makes. 1.8.9 sends them to Lunar's own stack. */
final class Lunar {
    private Lunar() {}

    static Class<?> type(Object neighbor, String name) { return Lunar.class; }

    static Object call(Object target, String name, Object... arguments) {
        if (name.equals(LunarNames.POP_CLIP)) { Minecraft.canvas.unclip(); return null; }
        int[] area = (int[]) arguments[0];
        double s = Canvas.scale();
        int top = Display.getHeight() - area[1] - area[3];
        // Whole interface units, rounded inwards so nothing shows past the list.
        Minecraft.canvas.clip((int) Math.floor(area[0] / s), (int) Math.ceil(top / s), (int) Math.ceil((area[0] + area[2]) / s), (int) Math.floor((top + area[3]) / s));
        return null;
    }
}
