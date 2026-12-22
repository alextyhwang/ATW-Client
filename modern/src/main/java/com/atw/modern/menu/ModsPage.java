package com.atw.modern.menu;

import com.atw.modern.Config;
import com.atw.modern.ModList;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import net.minecraft.client.gui.screens.Screen;

/** The ATW mods and their settings. A mod with no meaning on this version says so instead of doing nothing. */
public final class ModsPage extends AtwScreen {
    private int chosen;
    private double scroll;
    private ModList.Row waiting;

    public ModsPage(Screen parent) {
        super("ATW Options", parent);
    }

    @Override
    protected void page(Canvas c) {
        c.fill(200, 80, 1240, 730, Look.BODY);
        c.fill(200, 80, 1240, 146, 0xFF252526);
        Look.text(c, "Mods", 226, 102, 24, Look.TEXT);
        button(c, "Packs", 980, 92, 110, 38, 16, false, () -> Mc.open(new PacksPage(parent)));
        button(c, "Done", 1106, 92, 110, 38, 16, true, this::close);
        int y = 164;
        for (int i = 0; i < ModList.ALL.size(); i++) {
            ModList.Mod mod = ModList.ALL.get(i);
            int at = i;
            boolean hot = spot(mod.name, 218, y, 300, 58, () -> { chosen = at; scroll = 0; waiting = null; });
            c.fill(218, y, 518, y + 58, i == chosen ? 0xFF46474D : hot ? 0xFF3A3A3D : 0xFF2B2B2D);
            if (i == chosen) c.fill(218, y, 222, y + 58, 0xFF000000 | Theme.accent().middle);
            Look.text(c, mod.name, 236, y + 11, 16, mod.off == null ? Look.TEXT : Look.OFF);
            Look.text(c, mod.state(), 236, y + 34, 12, mod.off == null ? Look.QUIET : 0xFFE0A050);
            y += 66;
        }
        ModList.Mod mod = ModList.ALL.get(chosen);
        c.fill(536, 164, 1222, 712, 0xFF2B2B2D);
        Look.text(c, mod.name, 560, 184, 24, Look.TEXT);
        int line = 222;
        for (String part : wrap(mod.off == null ? mod.about : mod.about + " " + mod.off, 630, 14)) {
            Look.text(c, part, 560, line, 14, Look.QUIET);
            line += 22;
        }
        line += 14;
        for (ModList.Row row : mod.rows) {
            Look.text(c, row.name, 560, line + 8, 16, Look.TEXT);
            if (row.text != null) Look.text(c, row.text, 560, line + 30, 12, Look.OFF);
            boolean hot = over(1080, line, 122, 36);
            if (row.toggle()) {
                spot(row.name, 1080, line, 122, 36, () -> row.press.accept(0));
                Look.toggle(c, 1150, line + 6, (Boolean) row.get.get(), hot);
            } else {
                button(c, waiting == row ? "Press a key" : String.valueOf(row.get.get()), 1052, line, 150, 34, 14, waiting == row, () -> {
                    if (row.key) waiting = row;
                    else row.press.accept(0);
                });
            }
            line += row.text == null ? 42 : 54;
        }
    }

    static java.util.List<String> wrap(String text, int room, int size) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String line = "";
        for (String word : text.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (Look.width(longer, size) > room) {
                out.add(line);
                line = word;
            } else line = longer;
        }
        out.add(line);
        return out;
    }

    @Override
    protected boolean key(int code) {
        if (waiting == null) return false;
        waiting.press.accept(code == ESC ? 0 : code);
        Config.get().save();
        waiting = null;
        return true;
    }
}
