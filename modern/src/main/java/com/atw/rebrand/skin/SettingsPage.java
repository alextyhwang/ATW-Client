package com.atw.rebrand.skin;

import com.atw.modern.link.LunarMods;
import java.util.List;
import java.util.Locale;

/** Lunar's general settings by group, with our menu's own color and sounds in front. */
final class SettingsPage {
    private static final List<String> GROUPS = List.of("General", "Performance", "Controls");
    private static int group;

    private SettingsPage() {}

    static void reset() {
        group = 0;
        OptionRows.close();
    }

    static void draw() {
        OptionRows.group(LunarMods.GROUPS.get(group));
        Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
        OptionRows.draw();
        OptionRows.searchField(ModsWindow.LEFT + ModsWindow.INSET, 300);
        Page.filters(GROUPS, group, 1240, chosen -> { Sounds.play("click"); group = chosen; });
    }
}
