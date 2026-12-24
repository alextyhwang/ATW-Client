package com.atw.rebrand.skin;

import com.atw.rebrand.skin.PackLink.Row;
import com.atw.rebrand.skin.PackLink.Span;
import java.util.ArrayList;
import java.util.List;

/**
 * The right third of the Packs page while a pack is open, with the look of {@link ModSide}: what the pack looks like, and below it its
 * icon, name and version, what it says about itself, its file, and what can be done with it.
 */
final class PackSide {
    /** The list keeps two columns of the Mods page's three. */
    static final float WIDTH = ModCard.WIDTH, LIST = ModsWindow.WIDTH - WIDTH - 15, LEFT = ModsWindow.LEFT + LIST + 15;
    private static final float TOP = ModsWindow.LIST, END = ModsWindow.END, HIGH = 191, PAD = ModsWindow.INSET, ICON = 64, X = LEFT + PAD, ROOM = WIDTH - 2 * PAD, STEP = 22;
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
        float size = alone ? 112 : ICON, iconX = alone ? LEFT + (WIDTH - size) / 2 : X, iconY = alone ? TOP + (HIGH - size) / 2 : y;
        int side = Math.round(size * s), icon = look == null || look.icon() == null ? 0 : PackLooks.icon(look, side);
        if (icon != 0) Paint.texture(icon, Math.round(Paint.x(iconX)), Math.round(Paint.y(iconY)), side, side, 0, 0, 1, 1, 0xFFFFFFFF);
        else PacksPage.icon(row, iconX, iconY, size);
        List<List<Span>> name = lines(row, LEFT + WIDTH - PAD - left);
        float at = alone ? y : y + (ICON - (name.size() + 1) * 23 + 8) / 2;
        for (List<Span> line : name) {
            PacksPage.name(row, line, left, at, LEFT + WIDTH - PAD - left);
            at += 23;
        }
        if (!row.version.isEmpty()) Page.text(Page.fit(row.version, 17, LEFT + WIDTH - PAD - left), left, at + 1, 17, row.warn ? PacksPage.WARNING : 0xFF000000 | Theme.accent().top);

        y = alone ? at + 35 : y + ICON + 18;
        for (String text : new String[] {row.usable || row.active ? row.warning : row.note, row.about}) {
            if (text.isEmpty()) continue;
            List<String> lines = ModAbout.wrap(text, 17, ROOM);
            for (int i = 0; i < lines.size() && y + 17 <= FILE - 12; i++) {
                // The last one there is room for says that it goes on.
                String line = i + 1 < lines.size() && y + STEP + 17 > FILE - 12 ? Page.cut(lines.get(i) + " " + lines.get(i + 1), 17, ROOM) : lines.get(i);
                Page.text(line, X, y, 17, text.equals(row.about) ? Surface.TEXT : PacksPage.WARNING);
                y += STEP;
            }
            y += 8;
        }

        String bytes = link.size(row.path);
        float wide = Page.wide(bytes, 17);
        if (!bytes.isEmpty()) Page.text(bytes, LEFT + WIDTH - PAD - wide, FILE, 17, Surface.QUIET);
        String file = row.file();
        float room = ROOM - wide - 16;
        Page.text(Page.wide(file, 17) > room ? Page.cut(file, 17, room) : file, X, FILE, 17, Surface.QUIET);
        if (Page.over(X, FILE - 6, ROOM, 28)) Page.tip(row.path);

        float x = X;
        if (row.active) {
            PacksPage.button("Remove", x, BUTTONS, 92, false, live, () -> link.remove(row));
            PacksPage.small(Icon.UP, x + 100, BUTTONS, row.sideUp, live && !row.first, () -> link.move(row, 1));
            PacksPage.small(Icon.DOWN, x + 148, BUTTONS, row.sideDown, live && !row.last, () -> link.move(row, -1));
        } else if (row.usable) PacksPage.button("Use", x, BUTTONS, 92, true, live, () -> link.use(row));
        if (!row.path.isEmpty()) PacksPage.button("Show file", LEFT + WIDTH - PAD - 104, BUTTONS, 104, false, true, () -> PacksPage.showFile(new java.io.File(row.path)));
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
