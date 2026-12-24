package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.opengl.DisplayMode;

/** The resolutions the screen offers for full screen. */
public final class Screens {
    static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");

    private Screens() {}

    /** In OptiFine's order, after the desktop's own. Lunar moves OptiFine's class into a package. */
    static List<String> resolutions() {
        List<String> names = new ArrayList<>(List.of("Same as desktop"));
        try {
            for (DisplayMode mode : (DisplayMode[]) Class.forName("net.optifine.Config").getMethod("getDisplayModes").invoke(null)) names.add(name(mode.getWidth(), mode.getHeight(), mode.getFrequency()));
        } catch (ReflectiveOperationException | LinkageError other) { ATWRebrand.log("OptiFine names no resolutions: " + other); }
        return names;
    }

    static String name(int width, int height, int hertz) { return width + " x " + height + (hertz > 0 ? ", " + hertz + " Hz" : ""); }

    /** A Mac always shows its own resolution and has no row for another one, so one set before must not stay behind. */
    public static void begin() {
        if (!MAC) return;
        try {
            java.lang.reflect.Field mode = net.minecraft.client.settings.GameSettings.class.getField("ofFullscreenMode");
            if ("Default".equals(mode.get(GameOptions.settings()))) return;
            mode.set(GameOptions.settings(), "Default");
            GameOptions.settings().saveOptions();
        } catch (ReflectiveOperationException none) { ATWRebrand.log("No resolution to put back: " + none); }
    }
}
