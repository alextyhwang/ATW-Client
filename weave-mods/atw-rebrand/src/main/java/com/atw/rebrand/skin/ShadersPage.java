package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.skin.ShaderLink.Row;
import com.atw.rebrand.skin.ShaderLink.State;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.opengl.Display;

/** Shader looks as large pictures, Off first. A click opens one over the whole window ({@link ShaderPreview}); from there it is used or tried. */
public final class ShadersPage {
    private static final float LEFT = ModsWindow.LEFT, WIDTH = ModsWindow.WIDTH, RIGHT = LEFT + WIDTH, LIST = ModsWindow.LIST, END = ModsWindow.END;
    private static final float GAP = 14, WIDE = (WIDTH - GAP) / 2, HIGH = 221, ROW = 46, STEP = 52, OFFER = 58;
    private static final int CARD = 0xFF313135, OVER = 0xFF3C3C41;

    private static final Scroll SCROLL = new Scroll();
    private static final Map<String, Object> KEYS = new HashMap<>();
    private static final Object LEVELS = new Object();
    private static boolean opened, focused;

    private ShadersPage() {}

    static void reset() {
        opened = false;
        SCROLL.reset();
        KEYS.clear();
        ShaderPreview.close();
        ShaderPictures.reset();
    }

    static void wheel(int amount) { if (!ShaderPreview.open()) SCROLL.wheel(amount); }

    /** The preview fills the window: no frame, no tabs. */
    static boolean full() { return ShaderPreview.open(); }

    /** Back from the preview to the page. False when there is nothing to go back from. */
    static boolean back() {
        if (!ShaderPreview.open()) return false;
        ShaderPreview.close();
        return true;
    }

    static boolean key(int code) { return ShaderPreview.open() && ShaderPreview.key(code); }

    static void draw() {
        ShaderEngine engine = Shaders.ENGINE;
        if (!engine.present()) {
            bar(null, "");
            centered(engine.version().equals("1.8.9") ? "OptiFine is missing, and shaders need it." : "Iris is switched off or missing. Shaders need it; the Mods page turns it on.", null);
            return;
        }
        ShaderLink link = Shaders.LINK;
        link.inUse();
        ShaderPictures.frame();
        // Back from a browser, the folder or Iris's own page.
        boolean active = Display.isActive();
        if (!opened || active && !focused) {
            link.open(engine);
            if (Shaders.fps > 0) link.fps(Shaders.fps);
        }
        opened = true;
        focused = active;
        String loading = Shaders.work();
        if (ShaderPreview.open()) { ShaderPreview.draw(loading); return; }

        State state = link.state();
        bar(state, loading);
        if (link.failed()) { centered("The list of looks could not be opened.", "Use the engine's own page"); return; }
        if (state == null) return;
        float top = LIST;
        if (!state.offer().button().isEmpty()) { offer(state.offer()); top += OFFER; }
        boolean live = !Shaders.busy();
        int cards = 0;
        for (Row row : state.rows()) if (row.card()) cards++;
        float tall = (cards + 1) / 2 * (HIGH + GAP);
        SCROLL.measure(tall + (state.rows().size() - cards) * STEP, END - top);
        Page.clip(LEFT, top, WIDTH, END - top);
        float y = top - SCROLL.at(), line = y + tall;
        int card = 0;
        for (Row row : state.rows()) {
            if (row.card()) {
                float at = y + card / 2 * (HIGH + GAP);
                if (at < END && at + HIGH > top) card(row, LEFT + card % 2 * (WIDE + GAP), at, live);
                card++;
            } else {
                if (line < END && line + STEP > top) line(row, line, live);
                line += STEP;
            }
        }
        Page.unclip();
        SCROLL.bar(1256, top, END - top);
    }

    private static void bar(State state, String loading) {
        Page.rect(LEFT, ModsWindow.TOP, WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
        float right = RIGHT - 7;
        if (Shaders.ENGINE.present()) {
            right -= 146;
            Page.button("All settings", right, ModsWindow.TOP + 7, 146, 34, Surface.Size.SMALL, 19, false, "shaders.settings", button -> settings());
            right -= 12 + 146;
            Page.button("Open folder", right, ModsWindow.TOP + 7, 146, 34, Surface.Size.SMALL, 19, false, "shaders.folder", button -> { if (state != null) PacksPage.openFolder(new java.io.File(state.folder())); });
        }
        if (state != null && state.levels()) {
            right -= 14 + 270;
            Page.segments(new String[]{"Low", "Medium", "High"}, Math.max(0, state.level()), right, ModsWindow.TOP + 7, 270, 34, 18, !Shaders.busy(), LEVELS, choice -> Shaders.LINK.level(choice));
        }
        String words = !loading.isEmpty() ? loading : state == null ? Shaders.ENGINE.present() && !Shaders.LINK.failed() ? "Looking for looks..." : "" : state.status();
        List<String> lines = Page.wrap(words, 18, right - LEFT - ModsWindow.INSET - 20);
        float step = Page.leading(18, 20);
        for (int i = 0; i < Math.min(2, lines.size()); i++) Page.line(lines.get(i), LEFT + ModsWindow.INSET, ModsWindow.MIDDLE + (lines.size() == 1 ? 0 : step * i - step / 2), 18, Surface.QUIET);
    }

    private static void offer(ShaderLink.Offer offer) {
        Page.rect(LEFT, LIST, WIDTH, 48, 0xFF1B1B1E);
        Page.rect(LEFT, LIST, 5, 48, 0xFF000000 | Theme.accent().middle);
        float width = Page.width(offer.button(), 19) + 36;
        Page.text(Page.fit(offer.text(), 19, WIDTH - width - 60), LEFT + 20, Page.top(LIST + 24, 19), 19, Surface.TEXT);
        Page.button(offer.button(), RIGHT - 7 - width, LIST + 6, width, 32, Surface.Size.SMALL, 19, true, "shaders.offer", button -> Shaders.LINK.take(offer));
    }

    private static Object key(Row row) { return KEYS.computeIfAbsent(row.kind + row.key, ignored -> new Object()); }

    private static void card(Row row, float x, float y, boolean live) {
        boolean off = row.kind.equals("off"), over = Page.over(x, y, WIDE, HIGH);
        if (live) Page.area(x, y, WIDE, HIGH, button -> {
            if (!off) ShaderPreview.open(row.key);
            else if (!row.active) Shaders.LINK.use("");
        });
        float s = Paint.s, glow = Surface.hover(key(row), over);
        Theme.Accent accent = Theme.accent();
        if (row.active) Page.rect(x - 3, y - 3, WIDE + 6, HIGH + 6, 0xFF000000 | accent.middle);
        String name = (off ? "off" : row.key) + "-card";
        int width = Math.round(WIDE * s), height = Math.round(HIGH * s), picture = ShaderPictures.texture(name, width, height);
        if (picture != 0) Paint.texture(picture, Math.round(Paint.x(x)), Math.round(Paint.y(y)), width, height, 0, 0, 1, 1, 0xFFFFFFFF);
        Paint.begin();
        if (picture == 0) {
            // Without the pictures: evening light over water, in the accent color.
            Paint.gradient(Paint.x(x), Paint.y(y), WIDE * s, HIGH * 0.6f * s, off ? 0xFF4A4B52 : 0xFF000000 | accent.edge, off ? 0xFF5B5C64 : 0xFF000000 | accent.top);
            Paint.gradient(Paint.x(x), Paint.y(y + HIGH * 0.6f), WIDE * s, HIGH * 0.4f * s, off ? 0xFF3D3E45 : 0xFF000000 | accent.middle, off ? 0xFF33343A : 0xFF000000 | accent.bottom);
        }
        Paint.gradient(Paint.x(x), Paint.y(y + HIGH - 120), WIDE * s, 60 * s, 0x00131316, 0xB8131316);
        Paint.rect(Paint.x(x), Paint.y(y + HIGH - 60), WIDE * s, 60 * s, 0xB8131316);
        if (glow > 0) Paint.rect(Paint.x(x), Paint.y(y), WIDE * s, HIGH * s, Math.round(26 * glow) << 24 | 0xFFFFFF);
        Paint.end();
        float right = x + WIDE;
        if (!row.note.isEmpty()) chip(row.note, right -= Page.width(row.note, 16) + 20, y, 0xD91B1B1E, Surface.TEXT);
        if (row.active) chip("On now", x, y, 0xFF000000 | accent.middle, Surface.ON_ACCENT);
        Page.text(Page.fit(row.name, 26, WIDE - 36), x + 18, y + HIGH - 60, 26, Surface.LIT);
        Page.text(Page.fit(row.line, 17, WIDE - 36), x + 18, y + HIGH - 28, 17, Surface.TEXT);
        if (row.progress >= 0) Page.rect(x, y + HIGH - 6, WIDE * (float) Math.min(1, row.progress), 6, 0xFF000000 | accent.top);
    }

    private static void chip(String text, float x, float y, int back, int ink) {
        Page.rect(x, y, Page.width(text, 16) + 20, 30, back);
        Page.text(text, x + 10, y + 9, 16, ink);
    }

    private static void line(Row row, float y, boolean live) {
        if (row.kind.equals("header")) { OptionsPage.heading(row.name, LEFT, y + 8); return; }
        if (row.kind.equals("hint")) { Page.text(row.name, LEFT, y + 14, 18, Surface.QUIET); return; }
        Page.rect(LEFT, y + ROW, WIDTH, 3, 0xFF1C1C20);
        Page.rect(LEFT, y, WIDTH, ROW, Page.over(LEFT, y, WIDTH, ROW) ? OVER : CARD);
        if (row.active) Page.rect(LEFT, y, 5, ROW, 0xFF000000 | Theme.accent().middle);
        String name = Page.fit(row.name, 20, 480);
        Page.line(name, LEFT + 20, y + ROW / 2, 20, Surface.TEXT);
        float after = LEFT + 20 + Page.wide(name, 20) + 18, end = RIGHT - 14 - 80 - 20 - (row.active || !Shaders.canTry() ? 0 : 134);
        Page.line(Page.fit(row.line, 17, end - after), after, y + ROW / 2, 17, Surface.QUIET);
        if (row.active) { Page.text("On now", RIGHT - 14 - Page.width("On now", 17), Page.top(y + ROW / 2, 17), 17, 0xFF000000 | Theme.accent().top); return; }
        if (!live) return;
        Page.button("Use", RIGHT - 14 - 80, y + 7, 80, 32, Surface.Size.SMALL, 19, false, key(row), button -> Shaders.LINK.use(row.key));
        if (Shaders.canTry()) Page.button("Try it here", RIGHT - 14 - 80 - 10 - 124, y + 7, 124, 32, Surface.Size.SMALL, 19, false, KEYS.computeIfAbsent("try" + row.key, ignored -> new Object()), button -> ShaderTry.start(row.key));
    }

    private static void centered(String text, String button) {
        Page.text(text, 720 - Page.width(text, 21) / 2, 382, 21, Surface.TEXT);
        if (button != null) Page.small(button, 720 - 130, 424, 260, false, "shaders.own", pressed -> settings());
    }

    private static void settings() {
        // Whatever is chosen there is read again when the page comes back.
        opened = false;
        try { Shaders.ENGINE.openSettings(); }
        catch (Exception | LinkageError closed) { ATWRebrand.log("The shader settings did not open: " + closed); }
    }
}
