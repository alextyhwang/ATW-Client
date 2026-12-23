package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.skin.ShaderLink.Row;
import com.atw.rebrand.skin.ShaderLink.State;
import com.atw.rebrand.skin.ShaderLink.Task;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.opengl.Display;

/** Shader looks as pictures: one click uses one, Off comes first. The launcher's Shaders page shows the same. */
public final class ShadersPage {
    private static final float LEFT = ModsWindow.LEFT, WIDTH = ModsWindow.WIDTH, RIGHT = LEFT + WIDTH, LIST = 256, END = 634;
    private static final float GAP = 14, TILE = (WIDTH - 2 * GAP) / 3, PICTURE = 116, HIGH = 182, ROW = 46, STEP = 52, OFFER = 58;
    private static final int CARD = 0xFF313135, OVER = 0xFF3C3C41;

    private static final Scroll SCROLL = new Scroll();
    private static final Map<BufferedImage, DynamicTexture> TEXTURES = new HashMap<>();
    private static final Map<String, Object> KEYS = new HashMap<>();
    private static final Object LEVELS = new Object();
    private static boolean opened, focused;
    /** Building a pack stops the game for seconds, so the page says so first. Counts those frames. */
    private static Task next;
    private static int frames;

    private ShadersPage() {}

    static void reset() {
        opened = false;
        SCROLL.reset();
        for (DynamicTexture texture : TEXTURES.values()) texture.deleteGlTexture();
        TEXTURES.clear();
        KEYS.clear();
    }

    static void wheel(int amount) { SCROLL.wheel(amount); }

    static void draw() {
        ShaderEngine engine = Shaders.ENGINE;
        if (!engine.present()) {
            bar(null, "");
            centered(engine.version().equals("1.8.9") ? "OptiFine is missing, and shaders need it." : "Iris is switched off or missing. Shaders need it; the Mods page turns it on.", null);
            return;
        }
        ShaderLink link = Shaders.LINK;
        link.inUse();
        // Back from a browser, the folder or Iris's own page.
        boolean active = Display.isActive();
        if (!opened || active && !focused) {
            link.open(engine);
            if (Shaders.fps > 0) link.fps(Shaders.fps);
        }
        opened = true;
        focused = active;
        work();

        State state = link.state();
        String loading = next == null || next.pack() == null || next.pack().isEmpty() || next.later() ? "" : "Building the look. This takes a few seconds...";
        bar(state, loading);
        if (link.failed()) { centered("The list of looks could not be opened.", "Use the engine's own page"); return; }
        if (state == null) return;

        float top = LIST;
        if (!state.offer().button().isEmpty()) { offer(state.offer()); top += OFFER; }
        boolean live = next == null;
        float content = 0;
        int tiles = 0;
        for (Row row : state.rows()) if (row.tile()) tiles++;
        float tall = (tiles + 2) / 3 * (HIGH + GAP);
        content = tall + (state.rows().size() - tiles) * STEP;
        SCROLL.measure(content, END - top);
        Page.clip(LEFT, top, WIDTH, END - top);
        float y = top - SCROLL.at();
        int tile = 0;
        float line = y + tall;
        for (Row row : state.rows()) {
            if (row.tile()) {
                float at = y + tile / 3 * (HIGH + GAP);
                if (at < END && at + HIGH > top) tile(row, LEFT + tile % 3 * (TILE + GAP), at, live);
                tile++;
            } else {
                if (line < END && line + STEP > top) line(row, line, live);
                line += STEP;
            }
        }
        Page.unclip();
        SCROLL.bar(1256, top, END - top);
    }

    /** What the launcher's part asks the game to do, one thing at a time. */
    private static void work() {
        if (next == null) {
            next = Shaders.LINK.tasks.poll();
            frames = 0;
            return;
        }
        if (++frames < 3) return;
        Task now = next;
        next = null;
        if (now.renderer() != null) Shaders.ENGINE.wantRenderer(now.renderer());
        else Shaders.load(now.pack(), now.later());
    }

    // ---- Drawing ----

    private static void bar(State state, String loading) {
        Page.rect(LEFT, ModsWindow.TOP, WIDTH, 70, 0xFF1B1B1E);
        float right = RIGHT - 14;
        if (Shaders.ENGINE.present()) {
            right -= 132;
            Page.small("All settings", right, 183, 132, false, "shaders.settings", button -> settings());
            right -= 12 + 132;
            Page.small("Open folder", right, 183, 132, false, "shaders.folder", button -> { if (state != null) folder(state.folder()); });
        }
        if (state != null && state.levels()) {
            right -= 14 + 270;
            Page.segments(new String[]{"Low", "Medium", "High"}, Math.max(0, state.level()), right, 183, 270, 43, 18, next == null, LEVELS, choice -> Shaders.LINK.level(choice));
        }
        String words = !loading.isEmpty() ? loading : state == null ? Shaders.ENGINE.present() && !Shaders.LINK.failed() ? "Looking for looks..." : "" : state.status();
        List<String> lines = Page.wrap(words, 18, right - LEFT - 14 - 20);
        for (int i = 0; i < Math.min(2, lines.size()); i++) Page.text(lines.get(i), LEFT + 14, (lines.size() == 1 ? 197 : 186) + 23 * i, 18, Surface.QUIET);
    }

    private static void offer(ShaderLink.Offer offer) {
        Page.rect(LEFT, LIST, WIDTH, 48, 0xFF1B1B1E);
        Page.rect(LEFT, LIST, 5, 48, 0xFF000000 | Theme.accent().middle);
        float width = Page.width(offer.button(), 19) + 36;
        Page.text(Page.fit(offer.text(), 19, WIDTH - width - 60), LEFT + 20, LIST + 16, 19, Surface.TEXT);
        Page.button(offer.button(), RIGHT - 7 - width, LIST + 6, width, 32, Surface.Size.SMALL, 19, true, "shaders.offer", button -> Shaders.LINK.take(offer));
    }

    private static Object key(Row row) { return KEYS.computeIfAbsent(row.kind + row.key, ignored -> new Object()); }

    private static void tile(Row row, float x, float y, boolean live) {
        boolean over = Page.over(x, y, TILE, HIGH);
        if (live) Page.area(x, y, TILE, HIGH, button -> { if (!row.active) Shaders.LINK.use(row.key); });
        Theme.Accent accent = Theme.accent();
        float glow = Surface.hover(key(row), over);
        if (row.active) Page.rect(x - 3, y - 3, TILE + 6, HIGH + 6, 0xFF000000 | accent.middle);
        Page.rect(x, y, TILE, HIGH, glow > 0.5f ? OVER : CARD);
        picture(row, x, y);
        if (!row.note.isEmpty()) {
            float wide = Page.width(row.note, 16) + 18;
            Page.rect(x + TILE - wide, y, wide, 28, 0xD71B1B1E);
            Page.text(row.note, x + TILE - wide + 9, y + 8, 16, Surface.TEXT);
        }
        Page.text(Page.fit(row.name, 20, TILE - 24), x + 12, y + PICTURE + 12, 20, row.active ? Surface.LIT : Surface.TEXT);
        List<String> lines = Page.wrap(row.line, 15, TILE - 24);
        for (int i = 0; i < Math.min(2, lines.size()); i++) Page.text(lines.get(i), x + 12, y + PICTURE + 34 + 15 * i, 15, Surface.QUIET);
        if (row.progress >= 0) {
            Page.rect(x, y + PICTURE - 6, TILE, 6, 0xFF17171A);
            Page.rect(x, y + PICTURE - 6, TILE * (float) Math.min(1, row.progress), 6, 0xFF000000 | accent.top);
        }
    }

    private static void picture(Row row, float x, float y) {
        BufferedImage picture = row.picture.isEmpty() ? null : Shaders.LINK.picture(row.picture);
        if (picture != null) {
            int texture = TEXTURES.computeIfAbsent(picture, DynamicTexture::new).getGlTextureId();
            // The middle of the picture, as much of it as the tile's shape shows.
            float shown = Math.min(1, PICTURE / TILE * picture.getWidth() / picture.getHeight()), cut = (1 - shown) / 2;
            Paint.texture(texture, Paint.x(x), Paint.y(y), TILE * Paint.s, PICTURE * Paint.s, 0, cut, 1, 1 - cut, 0xFFFFFFFF);
            return;
        }
        // Without the pictures: evening light over water, in the accent color.
        Theme.Accent accent = Theme.accent();
        boolean off = row.kind.equals("off");
        Paint.begin();
        Paint.gradient(Paint.x(x), Paint.y(y), TILE * Paint.s, PICTURE * 0.6f * Paint.s, off ? 0xFF4A4B52 : 0xFF000000 | accent.edge, off ? 0xFF5B5C64 : 0xFF000000 | accent.top);
        Paint.gradient(Paint.x(x), Paint.y(y + PICTURE * 0.6f), TILE * Paint.s, PICTURE * 0.4f * Paint.s, off ? 0xFF3D3E45 : 0xFF000000 | accent.middle, off ? 0xFF33343A : 0xFF000000 | accent.bottom);
        Paint.end();
    }

    private static void line(Row row, float y, boolean live) {
        if (row.kind.equals("header")) { OptionsPage.heading(row.name, LEFT, y + 8); return; }
        if (row.kind.equals("hint")) { Page.text(row.name, LEFT + 4, y + 14, 18, Surface.QUIET); return; }
        Page.rect(LEFT, y + ROW, WIDTH, 3, 0xFF1C1C20);
        Page.rect(LEFT, y, WIDTH, ROW, Page.over(LEFT, y, WIDTH, ROW) ? OVER : CARD);
        if (row.active) Page.rect(LEFT, y, 5, ROW, 0xFF000000 | Theme.accent().middle);
        String name = Page.fit(row.name, 20, 560);
        Page.text(name, LEFT + 20, y + 15, 20, Surface.TEXT);
        Page.text(row.line, LEFT + 20 + Page.wide(name, 20) + 18, y + 17, 17, Surface.QUIET);
        if (row.active) Page.text("In use", RIGHT - 14 - Page.width("In use", 17), y + 17, 17, 0xFF000000 | Theme.accent().top);
        else if (live) Page.button("Use", RIGHT - 14 - 80, y + 5, 80, 32, Surface.Size.SMALL, 19, false, key(row), button -> Shaders.LINK.use(row.key));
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

    private static void folder(String path) {
        PacksPage.openFolder(new java.io.File(path));
    }
}
