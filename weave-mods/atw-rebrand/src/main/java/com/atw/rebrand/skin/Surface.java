package com.atw.rebrand.skin;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import org.lwjgl.input.Mouse;

/** The raised button from the launcher and every size of it the design uses. Real pixels throughout. */
final class Surface {
    /** edge, glow blur, glow spread, shadow drop, shadow blur: design pixels. */
    enum Size {
        LARGE(6, 11, 4, 9, 18, 0x55121122), NORMAL(4, 10, 3, 9, 13, 0x40090810),
        SMALL(4, 9, 2, 5, 10, 0x55070612), SWITCH(2, 5, 2, 0, 0, 0);

        final float edge, blur, spread, drop, softness;
        final int shadow;

        Size(float edge, float blur, float spread, float drop, float softness, int shadow) {
            this.edge = edge; this.blur = blur; this.spread = spread; this.drop = drop;
            this.softness = softness; this.shadow = shadow;
        }

        /** The design's size for a face this tall, in design pixels. */
        static Size of(float height) { return height >= 66 ? LARGE : height >= 47 ? NORMAL : height >= 30 ? SMALL : SWITCH; }
    }

    /** Text: normal, on an accent button, under the pointer, secondary, and on a disabled button. */
    static final int TEXT = 0xFFE8E9EE, ON_ACCENT = 0xFFF7F8FB, LIT = 0xFFFFFFFF, QUIET = 0xFFBDBDC4, OFF = 0xFF96979F;
    /** Under labels on buttons, and under text on dark panels or the background. */
    static final int TEXT_SHADOW = 0xBA17171F, DROP = 0xCC171721;
    /** Darker below the words of large buttons. */
    static final int DARK = 0xE60A0B12;
    private static final int TOP = 0xFF53555D, MIDDLE = 0xFF3D3E45, BOTTOM = 0xFF292A30, EDGE = 0xFF191A1F, GLOW = 0x21D8E3FF;
    private static final float BEND = 0.543269f, FADE_MILLIS = 90f;
    /** Words that keep their capitals when Lunar's all-caps labels become sentence case. */
    private static final Set<String> ACRONYMS = Set.of("ATW", "HUD", "FPS", "CPS", "LAN", "GUI", "UI", "PVP", "RGB", "ID", "URL", "OK", "VIP", "IP", "UHC", "F3", "MB", "GB", "TNT", "FOV", "NEU", "SBA");
    private static final Set<String> NAMES = Set.of("Hypixel", "Lunar", "Discord", "Minecraft", "Windows", "Zink", "Mojang", "Microsoft", "Spotify", "Twitch", "Mumble", "Bedwars", "Skywars", "Duels", "Skyblock",
            "Shift", "Ctrl", "Alt", "Tab", "Escape", "Nether", "End", "Overworld", "Roman", "Arabic", "English");
    private static final Map<Object, Fade> FADES = new WeakHashMap<>();

    /** Whether the last face drawn was an accent one; its label follows. */
    private static boolean accented;

    private static final class Fade { float value; long last = System.nanoTime(); boolean fresh = true; }

    private Surface() {}

    static float hover(Object button, boolean hovered) {
        Fade fade = FADES.computeIfAbsent(button, ignored -> new Fade());
        long now = System.nanoTime();
        float step = (now - fade.last) / 1_000_000f / FADE_MILLIS;
        fade.last = now;
        return fade.value = Math.max(0f, Math.min(1f, fade.value + (hovered ? step : -step)));
    }

    /** The next one starts from the beginning. */
    static void forget(Object button) { FADES.remove(button); }

    private static final Map<Object, Fade> SLIDES = new WeakHashMap<>();

    /** Where a switch's raised part is on its way to the chosen side. */
    static float slide(Object key, int target) {
        Fade slide = SLIDES.get(key);
        long now = System.nanoTime();
        if (slide == null) { SLIDES.put(key, slide = new Fade()); slide.value = target; }
        // Not on screen for a while: there is nothing to follow.
        else if (now - slide.last > 300_000_000L) slide.value = target;
        else slide.value += (target - slide.value) * (1 - (float) Math.exp(-(now - slide.last) / 45_000_000.0));
        slide.last = now;
        if (Math.abs(target - slide.value) < 0.005f) slide.value = target;
        return slide.value;
    }

    /**
     * Where a switch's thumb is: 0 for off, 1 for on. A switch that comes into view, as in a list that scrolls, is where it belongs;
     * it slides only when it is turned while somebody sees it.
     */
    static float flip(Object key, boolean on) {
        float target = on ? 1 : 0;
        long now = System.nanoTime();
        Fade slide = SLIDES.get(key);
        if (slide == null) SLIDES.put(key, slide = new Fade());
        if (slide.fresh || now - slide.last > 300_000_000L) slide.value = target;
        else {
            float step = (now - slide.last) / 1_000_000f / FADE_MILLIS;
            slide.value = target > slide.value ? Math.min(target, slide.value + step) : Math.max(target, slide.value - step);
        }
        slide.fresh = false;
        slide.last = now;
        return slide.value;
    }

    static boolean pressed(boolean hovered) { return hovered && Mouse.isButtonDown(0); }

    /** The page brightens a hovered button by a fifth and dims a pressed one slightly. */
    static float light(float over, boolean pressed) { return pressed ? 0.94f : 1 + 0.2f * over; }

    /** x, y, width and height are the face; the edge hangs below it. Returns how far a press moves it. */
    static float raised(float x, float y, float width, float height, Size size, Theme.Accent accent, float over, boolean pressed, boolean enabled) {
        float s = Paint.s, light = light(over, pressed), move = pressed && enabled ? Math.max(1, Math.round(2 * s)) : 0, edge = Math.max(1, Math.round(size.edge * s));
        // The bottom stays where it is.
        if (move > 0) edge = Math.max(1, edge - move);
        accented = accent != null;
        int top = TOP, middle = MIDDLE, bottom = BOTTOM, rim = EDGE, glow = GLOW;
        if (accent != null) {
            top = 0xFF000000 | accent.top; middle = 0xFF000000 | accent.middle; bottom = 0xFF000000 | accent.bottom; rim = 0xFF000000 | accent.edge;
            glow = accent == Theme.Accent.BLUE ? 0x42CEDFFF : 0x46000000 | Paint.mix(accent.top, 0xFFFFFF, 0.6f) & 0xFFFFFF;
        }
        if (!enabled) light = 0.62f;
        y += move;
        Paint.mark("button", "", x, y, width, height);
        Paint.begin();
        if (size.shadow != 0) Paint.softShadow(x, y + size.drop * s, width, height, size.softness * s, size.shadow);
        float bend = Paint.whole(height * BEND), face = Math.round(y + height) - y;
        Paint.rect(x, y + face, width, edge, Paint.brighten(rim, light));
        Paint.gradient(x, y, width, bend, Paint.brighten(top, light), Paint.brighten(middle, light));
        Paint.gradient(x, y + bend, width, height - bend, Paint.brighten(middle, light), Paint.brighten(bottom, light));
        Paint.innerGlow(x, y, width, height, size.blur * s, size.spread * s, glow);
        Paint.end();
        return move;
    }

    /** The loading bar turning into the main menu's first button. grown is 0 for the bar and 1 for the button. */
    static void between(float x, float y, float width, float height, float grown, Theme.Accent accent) {
        Size bar = Size.SWITCH, button = Size.NORMAL;
        float s = Paint.s, edge = Math.max(1, Math.round((bar.edge + (button.edge - bar.edge) * grown) * s)), bend = Paint.whole(height * BEND);
        accented = true;
        // A short brightening as the bar fills up, gone by the time it is a button.
        float light = 1 + 0.12f * (1 - grown) * Math.min(1, Reveal.time() / 60);
        int glow = accent == Theme.Accent.BLUE ? 0x42CEDFFF : 0x46000000 | Paint.mix(accent.top, 0xFFFFFF, 0.6f) & 0xFFFFFF;
        Paint.begin();
        Paint.softShadow(x, y + button.drop * s, width, height, button.softness * s, Math.round((button.shadow >>> 24) * grown) << 24 | button.shadow & 0xFFFFFF);
        Paint.rect(x, y + height, width, edge, Paint.brighten(0xFF000000 | accent.edge, light));
        Paint.gradient(x, y, width, bend, Paint.brighten(0xFF000000 | accent.top, light), Paint.brighten(0xFF000000 | accent.middle, light));
        Paint.gradient(x, y + bend, width, height - bend, Paint.brighten(0xFF000000 | accent.middle, light), Paint.brighten(0xFF000000 | accent.bottom, light));
        Paint.innerGlow(x, y, width, height, (bar.blur + (button.blur - bar.blur) * grown) * s, (bar.spread + (button.spread - bar.spread) * grown) * s, glow);
        Paint.end();
    }

    /** Centers a label on a face. Shrinks it only if the words would touch the sides. */
    static void label(String text, float x, float y, float width, float height, float designSize, float light, boolean enabled) {
        labelAt(text, x, y, width, height, Type.of(designSize), Type.LEAST, light, enabled);
    }

    /** size and least are real pixels. Words that are too long are cut; on Minecraft's own screens, where least is smaller, they get smaller first. */
    static void labelAt(String text, float x, float y, float width, float height, float size, float least, float light, boolean enabled) {
        float wide = Type.width(text, size), room = width - 4 * Paint.s;
        if (wide > room && size > least && least < Type.LEAST) wide = Type.width(text, size = Math.max(least, 8 * (float) Math.floor(size * room / wide / 8)));
        if (wide > room) {
            int end = text.length();
            while (end > 1 && Type.width(text.substring(0, end).trim() + "...", size) > room) end--;
            wide = Type.width(text = text.substring(0, end).trim() + "...", size);
        }
        boolean large = size == Type.of(Type.BUTTON);
        float left = (width - wide) / 2;
        // The shadow is one cell of the letters.
        Type.draw(text, size, x + (large ? Math.round(left) : Paint.whole(left)), y + Type.inside(height, size), ink(light, enabled), large ? size / Type.GRID : Paint.cell(), large ? DARK : TEXT_SHADOW);
    }

    static void text(String text, float x, float y, float size, float light, boolean enabled) {
        Type.draw(text, size, x, y, ink(light, enabled), Paint.cell(), TEXT_SHADOW);
    }

    /** Text and icons on the last face, for what {@link #light} gave it. */
    static int ink(float light, boolean enabled) {
        if (!enabled) return OFF;
        int color = accented ? ON_ACCENT : TEXT;
        return light < 1 ? Paint.brighten(color, light) : Paint.mix(color, LIT, Math.min(1, (light - 1) / 0.2f));
    }

    /** Minecraft's sliders: a groove for the raised handle. x, y, width and height are the whole control. */
    static void groove(float x, float y, float width, float height, boolean enabled) {
        float s = Paint.s;
        accented = false;
        Paint.begin();
        Paint.rect(x, y + s, width, height, 0x20FFFFFF);
        Paint.rect(x, y, width, height, enabled ? 0xFF222329 : 0xFF1B1C20);
        Paint.rect(x, y, width, Math.max(1, Math.round(3 * s)), 0x52121317);
        Paint.end();
    }

    /** A button holding only an icon. */
    static void iconButton(Icon icon, float x, float y, float width, float height, Object key, boolean hovered) { iconButton(icon, Icon.BOX, x, y, width, height, key, hovered); }

    /** box is the square the icon fits in, in design pixels. */
    static void iconButton(Icon icon, float box, float x, float y, float width, float height, Object key, boolean hovered) {
        float over = hover(key, hovered), size = box * Paint.s;
        boolean pressed = pressed(hovered);
        float move = raised(x, y, width, height, Size.of(height / Paint.s), null, over, pressed, true);
        Paint.begin();
        icon.draw(x + (width - size) / 2, y + move + (height - size) / 2, size, light(over, pressed));
        Paint.end();
    }

    /**
     * The recessed track and raised thumb with its two lines, as in the launcher (PixelToggle). x, y is the box of 56 x 24. The thumb is gray
     * where it is off and takes the accent on its way to the other side.
     */
    static void toggle(float x, float y, boolean on, float progress, float over) {
        float s = Paint.s, thumb = 28 * s;
        Paint.mark("switch", "", x, y, 56 * s, 24 * s);
        Paint.begin();
        Paint.rect(x, y, 56 * s, 24 * s, 0xFF222329);
        Paint.rect(x, y, 56 * s, 2 * s, 0x52121317);
        Paint.end();
        Theme.Accent accent = Theme.accent();
        float light = light(over, false), left = Math.round(x + 28 * s * progress), tall = 22 * s, bend = Paint.whole(tall * BEND), face = Math.round(y + tall) - y;
        int top = lit(TOP, accent.top, progress, light), middle = lit(MIDDLE, accent.middle, progress, light), bottom = lit(BOTTOM, accent.bottom, progress, light), rim = lit(EDGE, accent.edge, progress, light);
        Paint.begin();
        Paint.rect(left, y + face, thumb, Math.max(1, Math.round(Size.SWITCH.edge * s)), rim);
        Paint.gradient(left, y, thumb, bend, top, middle);
        Paint.gradient(left, y + bend, thumb, tall - bend, middle, bottom);
        Paint.innerGlow(left, y, thumb, tall, Size.SWITCH.blur * s, Size.SWITCH.spread * s, GLOW);
        for (float at : new float[] {left + 10 * s, left + 16 * s}) Paint.gradient(at, y + 6 * s, 2 * s, 10 * s, Paint.mix(rim, middle, 0.25f), rim);
        Paint.end();
    }

    private static int lit(int gray, int accent, float share, float light) { return Paint.brighten(Paint.mix(gray, 0xFF000000 | accent, share), light); }

    /** Lunar spaces capitals out as "E D I T   H U D"; returns "EDIT HUD". */
    static String unspaced(String text) {
        if (text.length() < 3) return text;
        for (int i = 1; i < text.length(); i += 2) if (text.charAt(i) != ' ') return text;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i += 2) out.append(text.charAt(i));
        return out.toString();
    }

    /** "Raw Mouse Input" as "Raw mouse input", leaving names and abbreviations alone. */
    static String quiet(String text) {
        StringBuilder out = new StringBuilder();
        for (String word : text.split(" ", -1)) {
            boolean plain = word.matches("[(]?[A-Z][a-z']+[):,]?") && !NAMES.contains(word.replaceAll("[^A-Za-z]", ""));
            out.append(out.length() == 0 ? "" : " ").append(plain && out.length() > 0 ? word.toLowerCase(java.util.Locale.ROOT) : word);
        }
        return out.toString();
    }

    /** Lunar writes labels in capitals; match the launcher's sentence case instead. */
    static String sentenceCase(String text) {
        // A few of Lunar's own labels have no translation and show their key, such as applyToAll.
        if (text.matches("[a-z]+([A-Z][a-z]+)+")) text = text.replaceAll("([A-Z])", " $1").toUpperCase(java.util.Locale.ROOT);
        if (!text.equals(text.toUpperCase(java.util.Locale.ROOT))) return text;
        StringBuilder out = new StringBuilder();
        for (String word : text.split(" ", -1)) {
            if (out.length() > 0) out.append(' ');
            if (ACRONYMS.contains(word)) out.append(word);
            else if (out.length() == 0 && !word.isEmpty())
                out.append(word.charAt(0)).append(word.substring(1).toLowerCase(java.util.Locale.ROOT));
            else out.append(word.toLowerCase(java.util.Locale.ROOT));
        }
        return out.toString();
    }
}
