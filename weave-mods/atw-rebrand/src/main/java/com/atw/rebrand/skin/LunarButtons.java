package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.util.Map;
import java.util.WeakHashMap;

/** Called from Lunar's shared button classes. Only drawing changes. */
public final class LunarButtons {
    /** Draws one component. Coordinates are real pixels, already adjusted for scrolling. */
    interface Painter { void paint(float x, float y, float width, float height, boolean hovered); }

    private static final Map<Object, Painter> PAINTERS = new WeakHashMap<>();
    private static boolean failed;

    private LunarButtons() {}

    /** The component is drawn at the menu size it was laid out with. */
    static void paint(Object component, Painter painter) {
        float notch = Paint.notch();
        PAINTERS.put(component, notch == 1 ? painter : (x, y, width, height, hovered) -> Paint.at(notch, () -> painter.paint(x, y, width, height, hovered)));
    }

    /** True when the component was drawn here and Lunar's own drawing should be skipped. */
    public static boolean custom(Object component, float x, float y, float width, float height, boolean hovered) {
        Painter painter = failed ? null : PAINTERS.get(component);
        if (painter == null) return false;
        try {
            float unit = Paint.open();
            try { painter.paint(x * unit, y * unit, width * unit, height * unit, hovered); }
            finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            return fail(error);
        }
    }

    public static boolean text(Object button, float x, float y, float width, float height, String text,
                               boolean hovered, boolean active, boolean special) {
        if (custom(button, x, y, width, height, hovered)) return true;
        if (failed || special || text == null) return false;
        String label = Surface.sentenceCase(Surface.unspaced(text));
        if (!Type.canDraw(label)) return false;
        try {
            float unit = Paint.open();
            try { labeled(label, x * unit, y * unit, width * unit, height * unit, button, hovered, active); }
            finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            return fail(error);
        }
    }

    /** A button whose given height includes its lower edge. */
    static void labeled(String label, float x, float y, float width, float height, Object key, boolean hovered, boolean primary) {
        Surface.Size size = Surface.Size.of(height / Paint.s - 4);
        float face = height - Math.round(size.edge * Paint.s), over = Surface.hover(key, hovered);
        boolean pressed = Surface.pressed(hovered);
        float move = Surface.raised(x, y, width, face, size, primary ? Theme.accent() : null, over, pressed, true);
        // Lunar's low buttons on Minecraft's screens follow the GUI scale; everywhere else letters keep their least size.
        boolean low = face < Type.LEAST * 1.1f;
        float type = size == Surface.Size.LARGE ? Type.of(Type.HEAD) : size == Surface.Size.NORMAL ? Type.of(Type.TITLE) : low ? Type.small(face * 0.62f) : Type.size(Math.min(Type.of(Type.NOTE), face * 0.62f));
        Surface.labelAt(label, x, y + move, width, face, type, low ? 8 : Type.LEAST, Surface.light(over, pressed), true);
    }

    /** Stands in for Lunar's rounded rectangle where Lunar still draws the contents. */
    public static void panel(Object matrix, float x, float y, float width, float height, float radius, int outer, int inner, int fill) {
        MenuShapes.surface(x, y, width, height, false, Math.max(0f, Math.min(1f, ((fill >>> 24) - 0x20) / 37f)));
    }

    static boolean fail(Throwable error) {
        if (!failed) {
            failed = true;
            ATWRebrand.log("Menu style turned off after an error: " + error);
            for (StackTraceElement line : error.getStackTrace()) if (line.getClassName().startsWith("com.atw")) ATWRebrand.log("  at " + line);
        }
        return false;
    }

    static boolean failed() { return failed; }
}
