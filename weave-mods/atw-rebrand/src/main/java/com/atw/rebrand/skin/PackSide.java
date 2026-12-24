package com.atw.rebrand.skin;

import com.atw.rebrand.skin.PackLink.Row;
import com.atw.rebrand.skin.PackLink.Span;
import java.util.ArrayList;
import java.util.List;

/**
 * The left third of the Packs page, with the look of {@link ModSide}: what the pack changes, and below it its icon, name, version and
 * what it is for, what it says about itself, its file, and what can be done with it.
 */
final class PackSide {
    static final float WIDTH = ModSide.WIDTH, LEFT = ModsWindow.LEFT;
    private static final float TOP = ModsWindow.LIST, END = ModsWindow.END, HIGH = 191, PAD = ModsWindow.INSET, ICON = 64, X = LEFT + PAD, ROOM = WIDTH - 2 * PAD;
    private static final float BUTTONS = END - PAD - 38, FILE = BUTTONS - 34;

    private PackSide() {}

    /** live is false while a pack is being added or the game is about to load the packs. */
    static void draw(PackLink link, Row row, PackLooks.Look look, boolean live) {
        float s = Paint.s;
        // Clicks on the panel itself do nothing, also not to the page below.
        Page.area(LEFT, TOP, WIDTH, ModsWindow.VIEW, button -> {});
        Page.rect(LEFT, TOP, WIDTH, ModsWindow.VIEW, 0xFF2B2B2E);
        int across = Math.round(WIDTH * s), down = Math.round(HIGH * s), texture = look == null ? PackLooks.before(across, down) : look.empty() ? 0 : PackLooks.picture(look, across, down);
        if (texture != 0) Paint.texture(texture, Math.round(Paint.x(LEFT)), Math.round(Paint.y(TOP)), across, down, 0, 0, 1, 1, 0xFFFFFFFF);
        else {
            Paint.begin();
            Paint.gradient(Paint.x(LEFT), Paint.y(TOP), WIDTH * s, HIGH * s, 0xFF3A3A40, 0xFF242428);
            Paint.end();
        }

        // Once is enough for an icon that is the picture too.
        boolean alone = look != null && look.empty();
        float y = TOP + HIGH + PAD, left = alone ? X : X + ICON + 14;
        float iconSize = alone ? 112 : ICON, iconX = alone ? LEFT + (WIDTH - iconSize) / 2 : X, iconY = alone ? TOP + (HIGH - iconSize) / 2 : y;
        int side = Math.round(iconSize * s), icon = look == null || look.icon() == null ? 0 : PackLooks.icon(look, side);
        if (icon != 0) Paint.texture(icon, Math.round(Paint.x(iconX)), Math.round(Paint.y(iconY)), side, side, 0, 0, 1, 1, 0xFFFFFFFF);
        else PacksPage.icon(row, iconX, iconY, iconSize);
        // In a small window letters are larger than the design's, and need more from line to line.
        float line = Page.leading(Type.ROW, 23), step = Page.leading(Type.NOTE, 22), tall = Type.of(Type.NOTE) * 0.95f / s, end = LEFT + WIDTH - PAD, names = end - left;
        List<List<Span>> name = lines(row, names);
        float block = name.size() * line + (row.what.isEmpty() ? 0 : step) + tall * 0.75f, at = alone ? y : y + Math.max(0, (ICON - block) / 2);
        for (List<Span> each : name) {
            PacksPage.name(row, each, left, at, names);
            at += line;
        }
        if (!row.version.isEmpty()) Page.text(Page.fit(row.version, Type.NOTE, names), left, at, Type.NOTE, row.warn ? PacksPage.WARNING : 0xFF000000 | Theme.accent().top);
        if (!row.what.isEmpty()) Page.text(Page.fit(row.what, Type.NOTE, names), left, at += step, Type.NOTE, Surface.TEXT);

        y = Math.max(at + tall, alone ? 0 : y + ICON) + 16;
        for (String text : new String[] {row.usable || row.active ? row.warning : row.note, row.about}) {
            if (text.isEmpty()) continue;
            List<String> lines = ModAbout.wrap(text, Type.NOTE, ROOM);
            for (int i = 0; i < lines.size() && y + tall <= FILE - 10; i++) {
                // The last one there is room for says that it goes on.
                boolean last = i + 1 < lines.size() && y + step + tall > FILE - 10;
                Page.text(last ? Page.cut(lines.get(i) + " " + lines.get(i + 1), Type.NOTE, ROOM) : lines.get(i), X, y, Type.NOTE, text.equals(row.about) ? Surface.TEXT : PacksPage.WARNING);
                y += step;
            }
            y += 8;
        }

        String bytes = link.size(row.path);
        float wide = Page.wide(bytes, Type.NOTE);
        Page.text(bytes, end - wide, FILE, Type.NOTE, Surface.QUIET);
        Page.text(Page.fit(row.file(), Type.NOTE, ROOM - wide - 16), X, FILE, Type.NOTE, Surface.QUIET);
        if (Page.over(X, FILE - 6, ROOM, 28)) Page.tip(row.path);

        float x = X;
        if (row.active) {
            x += button("Remove", x, false, live, () -> link.remove(row)) + 8;
            PacksPage.small(Icon.UP, x, BUTTONS, row.sideUp, live && !row.first, () -> link.move(row, 1));
            PacksPage.small(Icon.DOWN, x + 48, BUTTONS, row.sideDown, live && !row.last, () -> link.move(row, -1));
            x += 96;
        } else if (row.usable) x += button("Use", x, true, live, () -> link.use(row)) + 8;
        if (row.path.isEmpty()) return;
        String show = end - wide("Show file") >= x ? "Show file" : "Show";
        button(show, end - wide(show), false, true, () -> PacksPage.showFile(new java.io.File(row.path)));
    }

    private static float wide(String label) { return Math.max(label.length() > 7 ? 104 : 92, Page.width(label, Type.NOTE) + 16); }

    private static float button(String label, float x, boolean accent, boolean enabled, Runnable action) {
        PacksPage.button(label, x, BUTTONS, wide(label), accent, enabled, action);
        return wide(label);
    }

    /** The name in one line or two, broken between words. */
    private static List<List<Span>> lines(Row row, float room) {
        List<Span> whole = row.name.isEmpty() ? List.of(new Span(row.text, -1, false)) : row.name;
        float width = 0;
        for (Span span : whole) width += Page.wide(span.text(), 20);
        if (width <= room) return List.of(whole);
        List<Span> first = new ArrayList<>(), second = new ArrayList<>();
        float x = 0;
        for (Span span : whole) {
            // Each word keeps the gap before it.
            for (String word : span.text().split("(?= )|(?<=_)")) {
                float wide = Page.wide(word, 20);
                boolean fits = second.isEmpty() && (x + wide <= room || first.isEmpty());
                x += wide;
                List<Span> line = fits ? first : second;
                line.add(new Span(!fits && second.isEmpty() ? word.stripLeading() : word, span.color(), span.bold()));
            }
        }
        return second.isEmpty() ? List.of(first) : List.of(first, second);
    }
}
