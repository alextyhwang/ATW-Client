package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.skin.ShaderLink.Row;
import com.atw.rebrand.skin.ShaderLink.State;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.opengl.Display;

/** Shaders as large pictures, Off first. A click opens one over the whole window ({@link ShaderPreview}); from there it is used or tried. */
public final class ShadersPage {
    private static final float GAP = Room.GAP, HIGH = 220, ROW = 48, STEP = ROW + 4 + 4, OFFER = 60;

    private static float wide() { return 2 * (float) Math.floor((Room.width - GAP) / 4); }

    private static final int CARD = 0xFF313135, OVER = 0xFF3C3C41;

    private static final Scroll SCROLL = new Scroll();
    /** The cards until the launcher has said which there are, and how many there were the last time. */
    private static final Skeleton SOON = new Skeleton();
    private static int last = 4;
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
            centered(engine.version().equals("1.8.9") ? "Shaders need OptiFine, which is missing." : "Shaders need Iris. Turn it on in Mods.");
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
        if (link.failed()) { centered("The shaders could not be listed."); return; }
        SOON.expect(state == null);
        if (state == null) {
            Page.clip(Room.left, Room.list, Room.width, Room.end - Room.list);
            for (int i = 0; i < last; i++) shape(Room.left + i % 2 * (wide() + GAP), Room.list + i / 2 * (HIGH + GAP), SOON.amount());
            Page.unclip();
            return;
        }
        float top = Room.list;
        if (!state.offer().button().isEmpty()) { offer(state.offer()); top += OFFER; }
        boolean live = !Shaders.busy();
        int cards = 0;
        for (Row row : state.rows()) if (row.card()) cards++;
        float tall = (cards + 1) / 2 * (HIGH + GAP);
        last = cards;
        SCROLL.measure(tall + (state.rows().size() - cards) * STEP, Room.end - top);
        Page.clip(Room.left, top, Room.width, Room.end - top);
        float y = top - SCROLL.at(), line = y + tall;
        int card = 0;
        for (Row row : state.rows()) {
            if (row.card()) {
                float at = y + card / 2 * (HIGH + GAP);
                if (at < Room.end && at + HIGH > top) {
                    card(row, Room.left + card % 2 * (wide() + GAP), at, live);
                    shape(Room.left + card % 2 * (wide() + GAP), at, SOON.amount());
                }
                card++;
            } else {
                if (line < Room.end && line + STEP > top) line(row, line, live);
                line += STEP;
            }
        }
        Page.unclip();
        SCROLL.bar( top, Room.end - top);
    }

    /** The buttons begin the bar; what belongs to the shaders in use is at its end. */
    private static void bar(State state, String loading) {
        Page.rect(Room.left, Room.top, Room.width, Room.BAR, 0xFF1B1B1E);
        float left = Room.left + 8, right = Room.right - 8;
        if (Shaders.ENGINE.present()) {
            Page.button("All settings", left, Room.top + 8, 146, 32, Surface.Size.SMALL, Type.NOTE, false, "shaders.settings", button -> settings());
            left += 146 + 12;
            Page.button("Open folder", left, Room.top + 8, 146, 32, Surface.Size.SMALL, Type.NOTE, false, "shaders.folder", button -> { if (state != null) PacksPage.openFolder(new java.io.File(state.folder())); });
            left += 146 + 20;
        }
        if (state != null && state.levels()) {
            right -= 270;
            Page.segments(new String[]{"Low", "Medium", "High"}, Math.max(0, state.level()), right, Room.top + 8, 270, 36, Type.NOTE, !Shaders.busy(), LEVELS, choice -> Shaders.LINK.level(choice));
            right -= 20;
        } else right -= Room.INSET - 8;
        String words = !loading.isEmpty() ? loading : state == null ? "" : state.status();
        List<String> lines = Page.wrap(words, Type.NOTE, right - left);
        float step = 20;
        for (int i = 0; i < Math.min(2, lines.size()); i++)
            Page.line(lines.get(i), right - Page.width(lines.get(i), Type.NOTE), Room.middle + (lines.size() == 1 ? 0 : step * i - step / 2), Type.NOTE, Surface.QUIET);
    }

    private static void offer(ShaderLink.Offer offer) {
        Page.rect(Room.left, Room.list, Room.width, 48, 0xFF1B1B1E);
        Page.rect(Room.left, Room.list, 4, 48, 0xFF000000 | Theme.accent().middle);
        float width = Page.width(offer.button(), Type.NOTE) + 36;
        Page.text(Page.fit(offer.text(), Type.NOTE, Room.width - width - 60), Room.left + 20, Page.top(Room.list + 24, Type.NOTE), Type.NOTE, Surface.TEXT);
        Page.button(offer.button(), Room.right - 8 - width, Room.list + 6, width, 32, Surface.Size.SMALL, Type.NOTE, true, "shaders.offer", button -> Shaders.LINK.take(offer));
    }

    private static Object key(Row row) { return KEYS.computeIfAbsent(row.kind + row.key, ignored -> new Object()); }

    private static void shape(float x, float y, float amount) {
        Skeleton.piece(x, y, wide(), HIGH, 0xFF2B2B2E, amount);
        Skeleton.piece(x + 16, y + HIGH - 68, 180, 22, 0xFF39393C, amount);
        Skeleton.piece(x + 16, y + HIGH - 28, 280, 12, 0xFF39393C, amount);
    }

    private static void card(Row row, float x, float y, boolean live) {
        boolean off = row.kind.equals("off"), over = Page.over(x, y, wide(), HIGH);
        if (live) Page.area(x, y, wide(), HIGH, button -> {
            if (!off) ShaderPreview.open(row.key);
            else if (!row.active) Shaders.LINK.use("");
        });
        float s = Paint.s, glow = Surface.hover(key(row), over);
        Theme.Accent accent = Theme.accent();
        if (row.active) Page.rect(x - 4, y - 4, wide() + 8, HIGH + 8, 0xFF000000 | accent.middle);
        String name = (off ? "off" : row.key) + "-card";
        int width = Math.round(wide() * s), height = Math.round(HIGH * s), picture = ShaderPictures.texture(name, width, height);
        if (picture != 0) Paint.texture(picture, Math.round(Paint.x(x)), Math.round(Paint.y(y)), width, height, 0, 0, 1, 1, 0xFFFFFFFF);
        boolean soon = picture == 0 && ShaderPictures.soon(name, width, height);
        if (soon) Skeleton.piece(x, y, wide(), HIGH, 0xFF2B2B2E, 1);
        Paint.begin();
        if (picture == 0 && !soon) {
            // Without the pictures: evening light over water, in the accent color.
            Paint.gradient(Paint.x(x), Paint.y(y), wide() * s, 132 * s, off ? 0xFF4A4B52 : 0xFF000000 | accent.edge, off ? 0xFF5B5C64 : 0xFF000000 | accent.top);
            Paint.gradient(Paint.x(x), Paint.y(y + 132), wide() * s, 88 * s, off ? 0xFF3D3E45 : 0xFF000000 | accent.middle, off ? 0xFF33343A : 0xFF000000 | accent.bottom);
        }
        Paint.gradient(Paint.x(x), Paint.y(y + HIGH - 120), wide() * s, 60 * s, 0x00131316, 0xB8131316);
        Paint.rect(Paint.x(x), Paint.y(y + HIGH - 60), wide() * s, 60 * s, 0xB8131316);
        if (glow > 0) Paint.rect(Paint.x(x), Paint.y(y), wide() * s, HIGH * s, Math.round(26 * glow) << 24 | 0xFFFFFF);
        Paint.end();
        float right = x + wide();
        if (!row.note.isEmpty()) chip(row.note, right -= Page.width(row.note, Type.NOTE) + 20, y, 0xD91B1B1E, Surface.TEXT);
        if (row.active) chip("In use", x, y, 0xFF000000 | accent.middle, Surface.ON_ACCENT);
        Page.name(Page.fit(row.name, Type.HEAD, wide() - 32), x + 16, y + HIGH - (row.line.isEmpty() ? 44 : 68), Type.HEAD, Surface.LIT);
        if (!row.line.isEmpty()) Page.text(Page.fit(row.line, Type.NOTE, wide() - 32), x + 16, y + HIGH - 26, Type.NOTE, Surface.TEXT);
        if (row.progress >= 0) Page.rect(x, y + HIGH - 6, wide() * (float) Math.min(1, row.progress), 6, 0xFF000000 | accent.top);
    }

    private static void chip(String text, float x, float y, int back, int ink) {
        Page.rect(x, y, Page.width(text, Type.NOTE) + 20, 28, back);
        Page.text(text, x + 10, y + 8, Type.NOTE, ink);
    }

    private static void line(Row row, float y, boolean live) {
        if (row.kind.equals("header")) { OptionsPage.heading(row.name, Room.left, y + 8); return; }
        if (row.kind.equals("hint")) { Page.text(row.name, Room.left, y + 14, Type.NOTE, Surface.QUIET); return; }
        Page.rect(Room.left, y + ROW, Room.width, 4, 0xFF1C1C20);
        Page.rect(Room.left, y, Room.width, ROW, Page.over(Room.left, y, Room.width, ROW) ? OVER : CARD);
        if (row.active) Page.rect(Room.left, y, 4, ROW, 0xFF000000 | Theme.accent().middle);
        String name = Page.fit(row.name, Type.ROW, 480);
        Page.name(name, Room.left + 20, Page.top(y + ROW / 2, Type.ROW), Type.ROW, Surface.TEXT);
        float after = Room.left + 20 + Page.wide(name, Type.ROW) + 18, end = Room.right - 14 - 80 - 20 - (row.active || !Shaders.canTry() ? 0 : 90);
        Page.line(Page.fit(row.line, Type.NOTE, end - after), after, y + ROW / 2, Type.NOTE, Surface.QUIET);
        if (row.active) { Page.text("In use", Room.right - 14 - Page.width("In use", Type.NOTE), Page.top(y + ROW / 2, Type.NOTE), Type.NOTE, 0xFF000000 | Theme.accent().top); return; }
        if (!live) return;
        Page.button("Use", Room.right - 14 - 80, y + 6, 80, 32, Surface.Size.SMALL, Type.NOTE, false, key(row), button -> Shaders.LINK.use(row.key));
        if (Shaders.canTry()) Page.button("Try", Room.right - 14 - 80 - 10 - 80, y + 6, 80, 32, Surface.Size.SMALL, Type.NOTE, false, KEYS.computeIfAbsent("try" + row.key, ignored -> new Object()), button -> ShaderTry.start(row.key));
    }

    private static void centered(String text) { Page.text(text, 720 - Page.width(text, Type.ROW) / 2, 383, Type.ROW, Surface.TEXT); }

    private static void settings() {
        // Whatever is chosen there is read again when the page comes back.
        opened = false;
        try { Shaders.ENGINE.openSettings(); }
        catch (Exception | LinkageError closed) { ATWRebrand.log("The shader settings did not open: " + closed); }
    }
}
