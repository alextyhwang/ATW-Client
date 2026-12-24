package com.atw.rebrand.skin;

import java.awt.Font;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Draws and measures Lunar's menu text in the launcher's face. */
public final class MenuText {
    private static final Map<Object, Float> SIZES = new WeakHashMap<>();
    private static final Map<String, String> CLEAN = new HashMap<>();
    /** Menus are laid out before they draw, so measuring needs the last known scale. */
    private static float scale = 2f;
    /** Design pixels per GUI unit on Minecraft's screens: at 1440 lines and GUI scale Large both agree. */
    static final float GAME_SCALE = 0.6f;

    private MenuText() {}

    private static String title;
    /** Set once the sign-in screen has its styled button. */
    static boolean signIn;

    /** While one of Lunar's options draws itself in a row, its name is set like the rows around it. */
    static void title(String name) { title = name; }

    static void useScale(float pixelsPerUnit) { scale = pixelsPerUnit; }

    public static float width(Object font, String text) {
        String clean = clean(text);
        return clean == null ? Float.NaN : clean.isEmpty() ? 0f : Type.width(clean, size(font, scale)) / scale;
    }

    /** x and y are Lunar's; halfHeight is what it calls the font height. */
    public static float draw(Object font, int halfHeight, String text, double x, double y, int color, boolean shadow) {
        String clean = clean(text);
        if (clean == null) return Float.NaN;
        // OptiFine writes its own version in the same corner.
        // The sign-in button draws its own words over Lunar's, which can be wider than the button.
        if (clean.isEmpty() || MenuShapes.crowded() && clean.startsWith("Version ") || signIn && !LunarButtons.failed() && clean.equalsIgnoreCase("Sign in with Microsoft")) return (float) x;
        int argb = color == 0x20FFFFFF ? Surface.TEXT : (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
        if (shadow) argb = (argb & 0xFCFCFC) >> 2 | argb & 0xFF000000;
        boolean onButton = MenuShapes.onButton((float) x + 1, (float) y + halfHeight), dark = (argb & 0xFFFFFF) == 0 && argb >>> 24 < 0x80;
        argb = readable(argb, onButton);
        boolean titled = title != null && Surface.quiet(clean).equals(title);
        if (titled) clean = title;
        if (titled) argb = Surface.TEXT;
        float unit = Paint.open(), size = titled ? Type.of(Type.ROW) : size(font, unit), middle = onButton ? MenuShapes.buttonMiddle() * unit : (float) (y + halfHeight) * unit;
        // Lunar draws a dark copy one unit away as a shadow; the design's falls further on buttons.
        if (dark) { argb = onButton ? Surface.TEXT_SHADOW : 0xB0171721; middle = middle - (onButton ? 0 : unit) + (onButton ? 4 : 2) * Paint.s * Math.min(1, size / Paint.s / 19); x -= 1; }
        if (titled) Type.draw(clean, size, (float) x * unit, middle - size * 0.375f - 0.6f * Paint.s, argb, 3 * Paint.s, Surface.DROP);
        else Type.draw(clean, size, (float) x * unit, middle - size * 0.375f - 0.6f * Paint.s, argb);
        Paint.close();
        return (float) x + Type.width(clean, size) / unit;
    }

    /** Lunar's thin gray text fades into the background at this weight. */
    private static int readable(int argb, boolean onButton) {
        int alpha = argb >>> 24, light = argb >> 8 & 255;
        if ((argb & 0xFFFFFF) == 0 && alpha < 0x80) return Math.min(255, alpha * 3) << 24;
        // Lunar also has light buttons with dark labels; every surface here is dark.
        boolean grey = Math.abs((argb >> 16 & 255) - light) < 12 && Math.abs((argb & 255) - light) < 12;
        if (onButton && (grey || light > 0x90) || grey && light >= 0xF0 && alpha >= 0xD8) return Surface.TEXT;
        if (light > 0x70 && alpha < 0xD8) return 0xD8000000 | argb & 0xFFFFFF;
        return grey && light >= 0x60 && light < 0xB0 ? argb & 0xFF000000 | 0xC4C4CA : argb;
    }

    /** Null when the face lacks a character or the text carries color codes. */
    private static String clean(String text) {
        if (text == null) return "";
        if (CLEAN.containsKey(text)) return CLEAN.get(text);
        String clean = Surface.sentenceCase(Surface.unspaced(text.replace("\n", "").replace("\r", "")));
        if (!clean.isEmpty() && (clean.indexOf('\u00a7') >= 0 || !Type.canDraw(clean))) clean = null;
        if (CLEAN.size() > 4096) CLEAN.clear();
        CLEAN.put(text, clean);
        return clean;
    }

    /** Lunar's point sizes in the design's type scale. */
    private static float size(Object font, float unit) {
        float points = SIZES.computeIfAbsent(font, MenuText::points);
        float design = points <= 12 ? 17 : points <= 14 ? 19 : points <= 16 ? 20 : points <= 18 ? 21 : points <= 22 ? 23 : 34;
        // Lunar's controls on Minecraft's screens follow the GUI scale; the window alone would make them overlap at a small one.
        net.minecraft.client.gui.GuiScreen screen = net.minecraft.client.Minecraft.getMinecraft().currentScreen;
        boolean game = screen != null && screen.getClass().getName().startsWith("net.minecraft.");
        if (game) return Type.small(Math.min(design, 17) * GAME_SCALE * unit);
        // Text is measured before it is drawn, when another page may have left its scale.
        float before = Paint.s;
        Paint.measure();
        try { return design > 30 ? Type.size(design * Paint.s) : Type.of(design); }
        finally { Paint.s = before; }
    }

    private static float points(Object font) {
        for (Class<?> c = font.getClass(); c != null; c = c.getSuperclass())
            for (Field field : c.getDeclaredFields())
                if (field.getType() == Font.class) try {
                    field.setAccessible(true);
                    return ((Font) field.get(font)).getSize2D();
                } catch (ReflectiveOperationException | RuntimeException unreadable) {
                    return 14f;
                }
        return 14f;
    }
}
