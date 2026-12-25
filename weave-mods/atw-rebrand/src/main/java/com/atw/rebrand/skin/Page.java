package com.atw.rebrand.skin;

import com.atw.rebrand.hook.LunarNames;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Mouse;

/**
 * The controls of one drawn frame. Drawing a control also registers what a click on it does,
 * so the picture and the click areas cannot drift apart. Positions are design pixels.
 */
final class Page {
    interface Action { void run(int button); }

    private record Area(float left, float top, float right, float bottom, Action action) {}

    private static final List<Area> AREAS = new ArrayList<>();
    private static final long TIP_NANOS = 350_000_000L;
    private static final float FAR = 1e9f;
    static float mouseX, mouseY;
    private static float clipTop = -FAR, clipBottom = FAR;
    private static String tip, lastTip;
    private static long tipSince;
    private static Object graphics;

    private Page() {}

    /** component is any Lunar object; it only serves to find Lunar's drawing class. */
    static void begin(Object component) {
        AREAS.clear();
        graphics = Lunar.type(component, LunarNames.GRAPHICS);
        mouseX = Mouse.getX();
        mouseY = Paint.windowHeight() - 1 - Mouse.getY();
        clipTop = -FAR;
        clipBottom = FAR;
        tip = null;
    }

    static boolean press(int button) {
        NumberBox.clicked();
        for (int i = AREAS.size() - 1; i >= 0; i--) {
            Area area = AREAS.get(i);
            if (mouseX < area.left || mouseX >= area.right || mouseY < area.top || mouseY >= area.bottom) continue;
            area.action.run(button);
            return true;
        }
        return false;
    }

    static boolean over(float x, float y, float width, float height) {
        float left = Paint.x(x), top = Paint.y(y);
        return mouseX >= left && mouseX < left + width * Paint.s && mouseY >= Math.max(top, clipTop) && mouseY < Math.min(top + height * Paint.s, clipBottom);
    }

    /** Registers a click area and says whether the pointer is in it. */
    static boolean area(float x, float y, float width, float height, Action action) {
        float left = Paint.x(x), top = Paint.y(y);
        AREAS.add(new Area(left, Math.max(top, clipTop), left + width * Paint.s, Math.min(top + height * Paint.s, clipBottom), action));
        return over(x, y, width, height);
    }

    /** Uses Lunar's own clip stack, so anything Lunar clips inside is cut to both. */
    static void clip(float x, float y, float width, float height) {
        int left = Math.round(Paint.x(x)), top = Math.round(Paint.y(y)), right = Math.round(Paint.x(x + width)), bottom = Math.round(Paint.y(y + height));
        clipTop = top;
        clipBottom = bottom;
        Lunar.call(graphics, LunarNames.ADD_CLIP, new Object[]{new int[]{left, (int) Paint.windowHeight() - bottom, right - left, bottom - top}});
    }

    /** Lunar takes this one off its stack itself. */
    static void clipLunar(float left, float top, float right, float bottom) {
        int up = Math.round(Math.max(top, clipTop)), down = Math.round(Math.min(bottom, clipBottom));
        Lunar.call(graphics, LunarNames.ADD_CLIP, new Object[]{new int[]{Math.round(left), (int) Paint.windowHeight() - down, Math.round(right - left), Math.max(0, down - up)}});
    }

    static void unclip() {
        clipTop = -FAR;
        clipBottom = FAR;
        Lunar.call(graphics, LunarNames.POP_CLIP);
    }

    // ---- Shapes and text ----

    static void rect(float x, float y, float width, float height, int argb) {
        Paint.begin();
        Paint.rect(Paint.x(x), Paint.y(y), width * Paint.s, height * Paint.s, argb);
        Paint.end();
    }

    /** Up to a whole GUI pixel, for whatever is laid out around the words. {@link #wide} has the exact number. */
    static float width(String text, float size) { return 2 * (float) Math.ceil(Type.share(text, size) / 2); }

    /** y is the top of the capitals. Game text falls back to the game's font when the pixel face lacks a character. */
    static void text(String text, float x, float y, float size, int argb) { text(text, x, y, size, argb, false); }

    /** The name of a thing in a list or on a card, in bold: a mod, a pack, a shader, a profile, a skin. Nothing else is. It is as long as without. */
    static void name(String text, float x, float y, float size, int argb) { text(text, x, y, size, argb, true); }

    private static void text(String text, float x, float y, float size, int argb, boolean bold) {
        if (text.isEmpty()) return;
        float pixels = Type.of(size);
        float top = Paint.y(y);
        if (Type.canDraw(text)) Type.draw(text, pixels, Paint.x(x), top, argb, Paint.cell(), Surface.DROP, bold);
        else foreign(text, Paint.x(x), top, pixels, argb, bold);
    }

    /** The y at which capitals of this size have their middle on the given line, where the icons and switches beside them have theirs. */
    static float top(float middle, float size) { return middle - 2 * (float) Math.ceil(Type.CAPITALS * Type.step(size) / Type.GRID / 4 - 0.01f); }

    /** Text in a row with icons or controls: placed by the middle of its capitals. */
    static void line(String text, float x, float middle, float size, int argb) { text(text, x, top(middle, size), size, argb); }

    /** The caret or the highlight of text at y: as far above its capitals as below them, for letters such as g. x and width are real pixels. */
    static void mark(float x, float width, float y, float size, float beyond, int color) {
        float capitals = Math.round(Type.capitals(Type.of(size))), top = Math.round(Paint.y(y)), more = Math.round(beyond * Paint.s);
        Paint.begin();
        Paint.rect(x, top - more, width, capitals + 2 * more, color);
        Paint.end();
    }

    private static void foreign(String text, float x, float y, float size, int argb, boolean bold) {
        // One of its pixels is one of ours.
        float scale = size / Type.GRID;
        Paint.mark("text", text, x, y, net.minecraft.client.Minecraft.getMinecraft().fontRendererObj.getStringWidth(text) * scale, 7 * scale);
        if (Paint.dry()) return;
        net.minecraft.client.renderer.GlStateManager.pushMatrix();
        net.minecraft.client.renderer.GlStateManager.translate(x, y, 0);
        net.minecraft.client.renderer.GlStateManager.scale(scale, scale, 1);
        net.minecraft.client.Minecraft.getMinecraft().fontRendererObj.drawStringWithShadow(text, 0, 0, argb);
        if (bold) net.minecraft.client.Minecraft.getMinecraft().fontRendererObj.drawStringWithShadow(text, Type.stronger(size) / scale, 0, argb);
        net.minecraft.client.renderer.GlStateManager.popMatrix();
    }

    /** Like {@link #width}, also for text the pixel face cannot draw. */
    static float wide(String text, float size) {
        if (text.isEmpty()) return 0;
        return Type.canDraw(text) ? Type.share(text, size)
                : net.minecraft.client.Minecraft.getMinecraft().fontRendererObj.getStringWidth(text) * Type.of(size) / Type.GRID / Paint.s;
    }

    /** As much of a text as fits, with dots after it. */
    static String cut(String text, float size, float room) {
        int end = text.length();
        while (end > 0 && wide(text.substring(0, end).trim() + "...", size) > room) end--;
        return text.substring(0, end).trim() + "...";
    }

    private static final java.util.Map<String, String> CUT = new java.util.HashMap<>();

    /** Cuts a label that would run into the next control. */
    static String fit(String text, float size, float room) {
        if (wide(text, size) <= room) return text;
        if (CUT.size() > 600) CUT.clear();
        return CUT.computeIfAbsent(Paint.s + "|" + size + "|" + room + "|" + text, key -> cut(text, size, room));
    }

    /** From one line of text to the next. */
    static final float LINE = 2 * Type.LINE;

    static List<String> wrap(String text, float size, float room) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.replace('\n', ' ').split(" ")) {
            String longer = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && wide(longer, size) > room) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else line = new StringBuilder(longer);
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }

    // ---- Controls ----

    /** A raised button; height is the face, without the edge below it. */
    static void button(String label, float x, float y, float width, float height, Surface.Size size, float type, boolean accent, Object key, Action action) {
        boolean hovered = area(x, y, width, height, action), pressed = Surface.pressed(hovered);
        float s = Paint.s, over = Surface.hover(key, hovered);
        float move = Surface.raised(Paint.x(x), Paint.y(y), width * s, height * s, size, accent ? Theme.accent() : null, over, pressed, true);
        if (label != null) Surface.labelAt(label, Paint.x(x), Paint.y(y) + move, width * s, height * s, Type.of(type), Type.LEAST, Surface.light(over, pressed), true);
    }

    static final float SMALL = 44;

    static void small(String label, float x, float y, float width, boolean accent, Object key, Action action) {
        button(label, x, y, width, SMALL, Surface.Size.SMALL, Type.NOTE, accent, key, action);
    }

    /** Around the raised part of a switch, and its lower edge. */
    private static final float AROUND = 4, UNDER = 2;

    /**
     * A recessed track with one raised part that slides to the chosen side, as SegmentSwitch in the launcher: the same dark all around the part and its edge, and the words in the middle of
     * the part. The parts are as wide as width has room for in whole GUI pixels; key is one object per switch.
     */
    static void segments(String[] names, int selected, float x, float y, float width, float height, float type, boolean enabled, Object key, Action choose) {
        float s = Paint.s, part = 2 * (float) Math.floor((width - 2 * AROUND) / names.length / 2), at = Surface.slide(key, selected), size = Type.of(type), face = height - 2 * AROUND - UNDER;
        width = 2 * AROUND + part * names.length;
        Paint.begin();
        Paint.rect(Paint.x(x), Paint.y(y), width * s, height * s, 0xFF17171A);
        Paint.rect(Paint.x(x), Paint.y(y + height), width * s, 2 * s, 0xFF2B2B2F);
        Paint.end();
        Surface.raised(Paint.loose(x + AROUND + part * at), Paint.y(y + AROUND), part * s, face * s, Surface.Size.SWITCH, enabled ? Theme.accent() : null, 0, false, enabled);
        for (int i = 0; i < names.length; i++) {
            int index = i;
            boolean over = area(x + AROUND + part * i, y, part, height, button -> { if (enabled && index != selected) choose.run(index); }), chosen = i == selected;
            float wide = Type.width(names[i], size) - size / Type.GRID;
            int color = !enabled ? Surface.OFF : chosen ? Surface.ON_ACCENT : over ? Surface.LIT : Surface.QUIET;
            Type.draw(names[i], size, Paint.x(x + AROUND + part * i) + Paint.whole((part * s - wide) / 2), Paint.y(y + AROUND) + Type.inside(face * s, size), color, Paint.cell(), Surface.TEXT_SHADOW);
        }
    }

    /** A bare icon in a square click area, for actions the design leaves room for. */
    static void icon(Icon icon, float x, float y, float side, String tooltip, Action action) {
        boolean hovered = area(x, y, side, side, action);
        if (hovered) tip(tooltip);
        float in = (side - Icon.BOX) / 2;
        Paint.mark("icon", tooltip, Paint.x(x + in), Paint.y(y + in), Icon.BOX * Paint.s, Icon.BOX * Paint.s);
        Paint.begin();
        icon.draw(Paint.x(x + in), Paint.y(y + in), Icon.BOX * Paint.s, hovered ? Surface.LIT : Surface.QUIET, true);
        Paint.end();
    }

    /** The word buttons on the right of the dark bar. They are laid out from their right end, closer together where the search, which ends at from, would be in their way. */
    static void filters(List<String> names, int selected, float from, float right, Action choose) {
        float x = right, words = 0, room = right - from, type = Type.BAR;
        for (String name : names) words += width(name, type);
        float loose = Math.max(0.4f, Math.min(1, (room - words) / (28 * names.size() + 12f * (names.size() - 1)))), pad = 2 * Math.round(7 * loose), gap = 2 * Math.round(6 * loose);
        for (int i = names.size() - 1; i >= 0; i--) {
            int index = i;
            float width = width(names.get(i), type) + 2 * pad;
            x -= width;
            boolean hovered = area(x, Room.top + 8, width, 32, button -> choose.run(index));
            if (i == selected) {
                rect(x, Room.top + 10, width, 32, 0xFF131316);
                rect(x, Room.top + 8, width, 32, hovered ? 0xFF4D4D54 : 0xFF404046);
            }
            line(names.get(i), x + pad, Room.middle, type, i == selected || hovered ? Surface.LIT : Surface.QUIET);
            x -= gap;
        }
    }

    // ---- Tooltips ----

    static void tip(String text) { if (text != null && !text.isEmpty()) tip = text; }

    /** A name that had to be cut is told in full, above what else there is to say. */
    static void whole(String text) { tip = tip == null ? text : text + "\n" + tip; }

    static void drawTip() {
        if (tip == null || !tip.equals(lastTip)) tipSince = System.nanoTime();
        lastTip = tip;
        if (tip == null || System.nanoTime() - tipSince < TIP_NANOS) return;
        List<String> lines = new ArrayList<>();
        for (String line : tip.split("\n")) lines.addAll(wrap(line, Type.NOTE, 380));
        float s = Paint.s, wide = 0;
        for (String line : lines) wide = Math.max(wide, width(line, Type.NOTE));
        float width = (wide + 24) * s, height = (lines.size() * LINE + 16) * s;
        float x = Math.round(Math.min(mouseX + 16 * s, Paint.windowWidth() - width - 8 * s)), y = Math.round(mouseY + 14 * s);
        if (y + height + 12 * s > Paint.windowHeight()) y = Math.round(mouseY - height - 14 * s);
        Paint.begin();
        Paint.softShadow(x, y + 5 * s, width, height, 14 * s, 0x66070612);
        Paint.rect(x, y + height, width, 4 * s, 0xFF0F0F12);
        Paint.rect(x, y, width, height, 0xFF1B1B1E);
        Paint.end();
        for (int i = 0; i < lines.size(); i++) {
            float size = Type.of(Type.NOTE), ty = y + (12 + LINE * i) * s;
            if (Type.canDraw(lines.get(i))) Type.draw(lines.get(i), size, x + 12 * s, ty, Surface.TEXT, 2 * s, 0xCC111116);
            else foreign(lines.get(i), x + 12 * s, ty, size, Surface.TEXT, false);
        }
    }
}
