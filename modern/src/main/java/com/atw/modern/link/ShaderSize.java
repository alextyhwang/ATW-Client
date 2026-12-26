package com.atw.modern.link;

import com.atw.modern.game.Setting;
import java.lang.reflect.Method;
import java.util.List;

/** The size of the world with shaders on: our Metal build lets it follow the screen's rate by itself. The one choice about it is to keep it full. */
public final class ShaderSize {
    private static Method now, set;
    private static boolean looked;

    private ShaderSize() {}

    /** The row for the Settings page, or nothing where no renderer can do it. */
    public static List<Setting> rows() {
        if (!looked) {
            looked = true;
            try {
                Class<?> scale = Class.forName("io.github.imcinq.puremetal.scale.ScaleConfig");
                now = scale.getMethod("packScale");
                set = scale.getMethod("setPackScale", boolean.class);
            } catch (ReflectiveOperationException | LinkageError none) {
                now = null;
            }
        }
        return now == null || !active() ? List.of() : List.of(new Setting(Setting.Kind.SWITCH, "atw.shaders.full", "Shaders at full size") {
            @Override public String text() { return "Sharper, but fewer FPS. Off, the world gets a little softer when shaders are too slow for the screen."; }

            @Override public boolean on() { return !automatic(); }

            @Override public void flip() { automatic(!automatic()); }

            @Override public boolean plain() { return automatic(); }

            @Override public void reset() { automatic(false); }
        });
    }

    private static boolean active() {
        try {
            return (boolean) Class.forName("io.github.imcinq.puremetal.backend.MetalUpscaler").getMethod("active").invoke(null);
        } catch (ReflectiveOperationException | LinkageError none) {
            return false;
        }
    }

    private static boolean automatic() {
        try {
            return (boolean) now.invoke(null);
        } catch (ReflectiveOperationException gone) {
            return true;
        }
    }

    private static void automatic(boolean to) {
        try {
            set.invoke(null, to);
        } catch (ReflectiveOperationException gone) {
            com.atw.modern.Atw.log("The size of shaders was not changed: " + gone);
        }
    }
}
