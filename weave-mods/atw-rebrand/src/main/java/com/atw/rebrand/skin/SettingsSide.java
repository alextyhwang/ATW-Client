package com.atw.rebrand.skin;

import java.util.List;

/** The left third of the Settings tab: what the settings are about, whoever made them. The settings themselves are where a mod's are, see {@link ModSide}. */
final class SettingsSide {
    /** The groups in their order, the same in every version. One without settings in a version is left out there. */
    static final String GENERAL = "General", VIDEO = "Video", PERFORMANCE = "Performance", SOUNDS = "Music & sounds", CONTROLS = "Controls", KEYS = "Key binds", CHAT = "Chat",
            SKIN = "Skin customization", ACCESSIBILITY = "Accessibility", LANGUAGE = "Language", ONLINE = "Online", WORLD = "World";
    static final List<String> ALL = List.of(GENERAL, VIDEO, PERFORMANCE, SOUNDS, CONTROLS, KEYS, CHAT, SKIN, ACCESSIBILITY, LANGUAGE, ONLINE, WORLD);

    private SettingsSide() {}

    /** hits is null, or how many settings of each group fit the search; then no group is the chosen one. */
    static void draw(List<String> names, int selected, int[] hits, Page.Action choose) {
        float left = ModsWindow.LEFT, high = ModsWindow.VIEW / ALL.size();
        Page.rect(left, ModsWindow.LIST, ModSide.WIDTH, ModsWindow.VIEW, 0xFF2B2B2E);
        for (int i = 0; i < names.size(); i++) {
            int index = i;
            float y = ModsWindow.LIST + high * i;
            boolean over = Page.area(left, y, ModSide.WIDTH, high, button -> choose.run(index)), chosen = hits == null && i == selected, found = hits != null && hits[i] > 0;
            if (chosen || over) Page.rect(left, y, ModSide.WIDTH, high, chosen ? 0xFF404046 : 0xFF343438);
            Page.line(names.get(i), left + ModsWindow.INSET, y + high / 2, Type.BAR, chosen || over ? Surface.LIT : found ? Surface.TEXT : hits != null ? 0xFF77777F : Surface.QUIET);
            if (found) Page.line(String.valueOf(hits[i]), left + ModSide.WIDTH - ModsWindow.INSET - Page.width(String.valueOf(hits[i]), Type.BAR), y + high / 2, Type.BAR, Surface.QUIET);
        }
    }
}
