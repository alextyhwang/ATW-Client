package com.atw.modern.menu;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.game.PackList;
import com.atw.modern.game.Pixels;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.screens.Screen;

/** The launcher's pack list inside the game. The launcher finds, sorts and words it; this draws and loads. */
public final class PacksPage extends AtwScreen {
    private static final PackLink link = new PackLink();
    private static final Map<String, Pixels> icons = new HashMap<>();
    private final List<String> before = PackList.chosen();
    private String search = "";
    private double scroll;
    private boolean asked;

    public PacksPage(Screen parent) {
        super("Resource packs", parent);
    }

    private void apply() {
        PackLink.State state = link.state();
        if (state != null && asked && !state.packs().equals(before)) PackList.use(state.packs());
    }

    @Override
    public void close() {
        apply();
        super.close();
    }

    private static Pixels icon(String id) {
        Pixels have = icons.get(id);
        BufferedImage from = have == null ? link.icon(id) : null;
        if (from == null) return have;
        have = new Pixels("pack/" + id, from.getWidth(), from.getHeight());
        for (int y = 0; y < have.height; y++) for (int x = 0; x < have.width; x++) have.set(x, y, from.getRGB(x, y));
        have.upload();
        icons.put(id, have);
        return have;
    }

    @Override
    protected void page(Canvas c) {
        if (!asked) {
            asked = true;
            link.open(PackList.folder(), before, List.of());
        }
        link.inUse();
        PackLink.State state = link.state();
        c.fill(200, 80, 1240, 730, Look.BODY);
        c.fill(200, 80, 1240, 146, 0xFF252526);
        Look.text(c, "Resource packs for " + MainMenu.version(), 226, 102, 24, Look.TEXT);
        button(c, "Done", 1106, 92, 110, 38, 16, true, this::close);
        c.fill(218, 160, 1222, 196, 0xFF1B1B1E);
        Look.text(c, search.isEmpty() ? state == null ? "Search packs" : state.hint() : search + "_", 232, 171, 16, search.isEmpty() ? Look.OFF : Look.TEXT);
        if (link.failed()) {
            Look.text(c, "The pack list needs the ATW launcher next to the game.", 226, 220, 16, 0xFFE0A050);
            return;
        }
        if (state == null) return;
        int top = 208, bottom = 690, tall = 0;
        for (PackLink.Row row : state.rows()) tall += row.pack() ? 66 : 34;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, tall - (bottom - top))));
        double y = top - scroll;
        c.clip((int) (left + 218 * unit), (int) (this.top + top * unit), (int) (left + 1222 * unit), (int) (this.top + bottom * unit));
        for (PackLink.Row row : state.rows()) {
            int h = row.pack() ? 66 : 34;
            if (y + h > top && y < bottom) row(c, row, (int) y, y >= top - 20 && y + h <= bottom + 20);
            y += h;
        }
        c.unclip();
        Look.text(c, state.status(), 226, 702, 14, Look.OFF);
    }

    /** For tests: what the buttons of a row do. */
    public boolean press(String button, String pack) {
        for (PackLink.Row row : link.state().rows()) {
            if (!row.pack() || !row.plain().startsWith(pack)) continue;
            if (button.equals("Use")) link.use(row);
            else if (button.equals("Remove")) link.remove(row);
            else link.move(row, button.equals("Up") ? 1 : -1);
            return true;
        }
        return false;
    }

    private void row(Canvas c, PackLink.Row row, int y, boolean live) {
        if (!row.pack()) {
            Look.text(c, row.text, 226, y + 12, 14, row.kind.equals("header") ? Look.QUIET : Look.OFF);
            return;
        }
        c.fill(218, y, 1222, y + 60, row.active ? 0xFF3A3B41 : 0xFF2B2B2D);
        Pixels icon = row.icon.isEmpty() ? null : icon(row.icon);
        if (icon != null) icon.draw(c, 226, y + 6, 48, 48);
        double x = 288;
        for (PackLink.Span span : row.name) {
            String part = Look.fit(span.text(), 16, 560 - (x - 288));
            Look.text(c, part, x, y + 10, 16, span.color() == -1 ? Look.TEXT : 0xFF000000 | span.color());
            x += Look.width(part, 16);
        }
        String version = row.version.isEmpty() ? "" : row.version;
        Look.text(c, version, 288, y + 34, 14, row.warn ? 0xFFE0A050 : Look.QUIET);
        Look.text(c, Look.fit(row.warn ? "Made for another version" + (row.note.isEmpty() ? "" : " - " + row.note) : row.note, 14, 420), 300 + Look.width(version, 14), y + 34, 14, row.warn ? 0xFFE0A050 : Look.OFF);
        if (!live) return;
        if (row.active) {
            button(c, "Up", 934, y + 12, 70, 32, 14, false, row.first ? null : () -> link.move(row, 1));
            button(c, "Down", 1014, y + 12, 80, 32, 14, false, row.last ? null : () -> link.move(row, -1));
            button(c, "Remove", 1104, y + 12, 104, 32, 14, false, () -> link.remove(row));
        } else {
            button(c, "Use", 1104, y + 12, 104, 32, 14, !row.warn, row.usable ? () -> link.use(row) : null);
        }
    }

    @Override
    protected void scrolled(double by) {
        scroll -= by * 60;
    }

    @Override
    protected boolean key(int code) {
        if (code == BACKSPACE && !search.isEmpty()) {
            search = search.substring(0, search.length() - 1);
            link.find(search);
            return true;
        }
        if (code == ESC && !search.isEmpty()) {
            search = "";
            link.find(search);
            return true;
        }
        return false;
    }

    @Override
    protected void typed(char ch) {
        if (ch < ' ' || search.length() > 40) return;
        search += ch;
        scroll = 0;
        link.find(search);
    }
}
