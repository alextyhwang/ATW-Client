package com.atw.rebrand.skin;

import com.atw.rebrand.skin.ShaderLink.Row;
import com.atw.rebrand.skin.ShaderLink.State;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Mouse;

/**
 * One look over the whole window, in the same places as every other look. A line to drag lies across the picture: Minecraft
 * without shaders on its left, with this look on its right.
 */
final class ShaderPreview {
    private static final String[] PLACES = {"day", "sunset", "night", "rain", "water", "cave", "nether"}, NAMES = {"Day", "Sunset", "Night", "Rain", "Water", "Cave", "Nether"};
    private static final Object SWITCH = new Object();
    private static String look;
    private static int place;
    private static float split = 0.5f;
    private static boolean dragging;
    /** Stays on screen until the next picture is read. */
    private static String left, right;

    private ShaderPreview() {}

    static boolean open() { return look != null; }

    static void open(String key) {
        look = key;
        left = right = null;
        dragging = false;
    }

    static void close() { look = null; }

    private static List<Row> looks(State state) {
        List<Row> looks = new ArrayList<>();
        if (state != null) for (Row row : state.rows()) if (row.kind.equals("look")) looks.add(row);
        return looks;
    }

    private static int index(List<Row> looks) {
        for (int i = 0; i < looks.size(); i++) if (looks.get(i).key.equals(look)) return i;
        return -1;
    }

    /** The places this look has a picture of. */
    private static List<Integer> places() {
        List<Integer> places = new ArrayList<>();
        for (int i = 0; i < PLACES.length; i++) if (ShaderPictures.has(look + "-" + PLACES[i])) places.add(i);
        return places;
    }

    static boolean key(int code) {
        List<Row> looks = looks(Shaders.LINK.state());
        if (code == GameShaders.LEFT || code == GameShaders.RIGHT) {
            List<Integer> places = places();
            if (!places.isEmpty()) place = places.get(Math.floorMod(places.indexOf(place) + (code == GameShaders.RIGHT ? 1 : -1), places.size()));
        } else if (code == GameShaders.UP || code == GameShaders.DOWN) turn(looks, code == GameShaders.DOWN ? 1 : -1);
        else return false;
        return true;
    }

    private static void turn(List<Row> looks, int by) {
        if (!looks.isEmpty()) look = looks.get(Math.floorMod(index(looks) + by, looks.size())).key;
    }

    static void draw(String loading) {
        State state = Shaders.LINK.state();
        List<Row> looks = looks(state);
        int at = index(looks);
        if (at < 0) { close(); return; }
        Row row = looks.get(at);
        float s = Paint.s, wide = Paint.windowWidth(), tall = Paint.windowHeight();
        // The window's edges in design pixels.
        float l = Paint.design(0, true), r = Paint.design(wide, true), t = Paint.design(0, false), b = Paint.design(tall, false);
        List<Integer> places = places();
        if (!places.isEmpty() && !places.contains(place)) place = places.get(0);

        Page.area(l, t, r - l, b - t, button -> dragging = true);
        if (dragging) {
            split = Math.max(0.02f, Math.min(0.98f, Page.mouseX / wide));
            if (!Mouse.isButtonDown(0)) dragging = false;
        }
        pictures(places.isEmpty() ? null : PLACES[place], wide, tall);

        if (!places.isEmpty()) {
            String[] names = new String[places.size()];
            for (int i = 0; i < names.length; i++) names[i] = NAMES[places.get(i)];
            float width = 104 * names.length + 8;
            Page.segments(names, places.indexOf(place), 720 - width / 2, t + 24, width, 44, Type.NOTE, true, SWITCH, chosen -> place = places.get(chosen));
        }
        if (looks.size() > 1) {
            arrow(Icon.LEFT, l + 24, looks, -1);
            arrow(Icon.RIGHT, r - 24 - 52, looks, 1);
        }
        bar(row, state, loading, l, r, b);
    }

    private static void pictures(String place, float wide, float tall) {
        int width = Math.round(wide), height = Math.round(tall), line = Math.round(wide * split);
        String before = "off-" + place, after = look + "-" + place;
        if (place != null && ShaderPictures.texture(before, width, height) != 0 | !ShaderPictures.has(before) && ShaderPictures.texture(after, width, height) != 0) {
            left = before;
            right = after;
        }
        Paint.begin();
        Paint.gradient(0, 0, wide, tall, 0xFF000000 | Theme.accent().edge, 0xFF17171A);
        Paint.end();
        if (right == null) {
            String text = place == null ? "No picture" : "";
            Page.text(text, 720 - Page.width(text, Type.ROW) / 2, 397, Type.ROW, Surface.TEXT);
            return;
        }
        int a = ShaderPictures.texture(left, width, height), z = ShaderPictures.texture(right, width, height);
        if (a == 0) line = 0;
        else Paint.texture(a, 0, 0, line, tall, 0, 0, line / wide, 1, 0xFFFFFFFF);
        if (z != 0) Paint.texture(z, line, 0, wide - line, tall, line / wide, 0, 1, 1, 0xFFFFFFFF);
        if (a == 0) return;
        float s = Paint.s, grip = 28 * s;
        Paint.begin();
        Paint.rect(line - 2 * s, 0, 4 * s, tall, 0xE6FFFFFF);
        Paint.softShadow(line - grip / 2, tall / 2 - grip, grip, 2 * grip, 10 * s, 0x66000000);
        Paint.rect(line - grip / 2, tall / 2 - grip, grip, 2 * grip, 0xFFF1F2F6);
        Paint.rect(line - 6 * s, tall / 2 - 12 * s, 4 * s, 24 * s, 0xFF7B7D86);
        Paint.rect(line + 2 * s, tall / 2 - 12 * s, 4 * s, 24 * s, 0xFF7B7D86);
        Paint.end();
        float middle = Paint.design(line, true), y = Paint.design(0, false) + 96;
        tag("Without", middle - 14 - Page.width("Without", Type.NOTE) - 20, y);
        tag("With", middle + 14, y);
    }

    private static void tag(String text, float x, float y) {
        Page.rect(x, y, Page.width(text, Type.NOTE) + 20, 32, 0xB3131316);
        Page.text(text, x + 10, y + 10, Type.NOTE, Surface.TEXT);
    }

    private static void arrow(Icon icon, float x, List<Row> looks, int by) {
        boolean over = Page.area(x, 405 - 40, 52, 80, button -> turn(looks, by));
        Page.rect(x, 405 - 40, 52, 80, over ? 0xE6313135 : 0x99131316);
        Paint.begin();
        icon.draw(Paint.x(x + 6), Paint.y(405 - 20), 40 * Paint.s, over ? Surface.LIT : Surface.TEXT, true);
        Paint.end();
    }

    private static void bar(Row row, State state, String loading, float l, float r, float b) {
        float top = b - 84;
        Page.area(l, top, r - l, 84, button -> { });
        Paint.begin();
        Paint.gradient(Paint.x(l), Paint.y(top - 60), (r - l) * Paint.s, 60 * Paint.s, 0x00131316, 0xD9131316);
        Paint.rect(Paint.x(l), Paint.y(top), (r - l) * Paint.s, 84 * Paint.s + 1, 0xD9131316);
        Paint.end();
        float x = l + 32;
        Page.text(row.name, x, top + 12, Type.HEAD, Surface.LIT);
        float after = x + Page.width(row.name, Type.HEAD) + 16;
        if (!row.note.isEmpty()) {
            Page.rect(after, top + 10, Page.width(row.note, Type.NOTE) + 20, 28, 0xFF404046);
            Page.text(row.note, after + 10, top + 18, Type.NOTE, Surface.TEXT);
        }
        String words = !loading.isEmpty() ? loading : row.active && !state.status().isEmpty() || row.progress >= 0 ? state.status() : row.line;

        float right = r - 32 - 110;
        Page.small("Back", right, top + 16, 110, false, "preview.back", button -> close());
        if (Shaders.canTry() && !row.active) {
            right -= 12 + 110;
            Page.small("Try", right, top + 16, 110, false, "preview.try", button -> ShaderTry.start(row.key));
        }
        right -= 12 + 130;
        if (row.active) Page.small("Turn off", right, top + 16, 130, false, "preview.use", button -> Shaders.LINK.use(""));
        else Page.small("Use", right, top + 16, 130, true, "preview.use", button -> Shaders.LINK.use(row.key));
        Page.text(Page.fit(words, Type.NOTE, right - x - 24), x, top + 52, Type.NOTE, Surface.QUIET);
        if (row.progress >= 0) Page.rect(l, b - 4, (r - l) * (float) Math.min(1, row.progress), 4, 0xFF000000 | Theme.accent().top);
    }
}
