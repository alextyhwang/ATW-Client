package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Checks every setting there is, of Minecraft, OptiFine, Lunar and ours, in the running game: put the class into the mod of a test package, open the
 * window with the tabs and call {@link #all} on the game's thread.
 */
public final class RowTour {
    private RowTour() {}

    private static final Set<String> OWN = new TreeSet<>();
    private static int rows, cut;

    private static void check(String where, String name, float left, Runnable drawing, Set<String> wrong) {
        List<Paint.Mark> marks = RowCheck.drawn(drawing);
        String found = RowCheck.touching(marks, left, Columns.RIGHT);
        rows++;
        if (marks.stream().anyMatch(mark -> mark.words().endsWith("..."))) cut++;
        if (found != null) wrong.add((int) Paint.windowWidth() + "x" + (int) Paint.windowHeight() + " " + where + " / " + name + ": " + found);
    }

    /** Every row in every window; answers how many there were and what is wrong with them. */
    public static String all(String least) {
        Set<String> wrong = new TreeSet<>();
        StringBuilder said = new StringBuilder();
        float x = Page.mouseX;
        Page.mouseX = -9999;
        try {
            for (float[] window : RowCheck.WINDOWS) {
                if (window[0] < Float.parseFloat(least)) continue;
                rows = cut = 0;
                Paint.pretended = window;
                Paint.roomy(true);
                each(wrong);
                said.append((int) window[0]).append(':').append(rows).append('/').append(cut).append(' ');
            }
        } finally {
            Page.mouseX = x;
            Paint.pretended = null;
            Paint.marks = null;
            Paint.roomy(false);
        }
        return "rows/cut " + said + "LUNAR " + OWN + " WRONG " + wrong.size() + " " + wrong.stream().limit(25).toList();
    }

    private static void lunar(String where, OptionsPage.Row row, Set<String> wrong) {
        // Lunar draws these itself.
        if (row.kind() == OptionsPage.Kind.OWN) { OWN.add(where + "/" + row.text()); return; }
        float left = ModSide.START + 24 * row.depth();
        check(where, row.text(), left + (row.kind() == OptionsPage.Kind.FOLD ? 0 : Columns.LEFT), () -> OptionsPage.row(row, 300, true, null), wrong);
    }

    private static void each(Set<String> wrong) {
        Object window = ModsWindow.window(), page = Lunar.get(window, WINDOW_SETTINGS);
        for (String group : GameRows.groups()) for (GameRow row : SettingsPage.rows(SettingsPage.made(group, page), "")) {
            if (row.lunar != null) lunar(group, row.lunar, wrong);
            else check(group, row.name, ModSide.START + Columns.LEFT, () -> SettingsPage.row(row, 300), wrong);
        }
        for (AtwMod mod : AtwMod.all()) for (AtwMod.Setting row : mod.settings) check(mod.name, row.name, ModSide.START + Columns.LEFT, () -> AtwModPage.row(row, 300), wrong);
        for (Object component : ModsWindow.list(Lunar.<List<Object>>get(Lunar.get(window, WINDOW_MODS), PAGE_CARDS))) {
            Object mod = Lunar.call(component, "getValue"), options = PAGES.computeIfAbsent(mod, ignored -> Lunar.create(Lunar.type(window, MOD_PAGE), window, mod));
            Lunar.bounds(options, 0, 0, 500, 300);
            for (OptionsPage.Row row : OptionsPage.rows(Lunar.<List<Object>>get(options, PAGE_OPTIONS), "")) lunar(ModsPage.id(Lunar.call(mod, MOD_DETAILS)), row, wrong);
        }
    }

    /** Whether Lunar passes on a click everywhere in the window, in real pixels: its bounds and those of the picture. */
    public static String bounds() {
        Object window = ModsWindow.window();
        net.minecraft.client.gui.ScaledResolution gui = new net.minecraft.client.gui.ScaledResolution(net.minecraft.client.Minecraft.getMinecraft());
        float unit = gui.getScaleFactor(), right = (Lunar.x(window) + Lunar.width(window)) * unit, bottom = (Lunar.y(window) + Lunar.height(window)) * unit;
        Paint.roomy(true);
        String said = "clicks reach " + right + "," + bottom + " of " + Paint.x(1272) + "," + Paint.y(737);
        boolean wrong = right < Paint.x(1272) - 2 || bottom < Paint.y(737) - 2;
        Paint.roomy(false);
        return said + (wrong ? " WRONG" : " fine");
    }

    /** For pictures: moves the list of the open group to its heading of that number. */
    public static String part(String group, String number) {
        int left = Integer.parseInt(number);
        for (GameRow row : SettingsPage.made(group, ModsWindow.content())) if (row.kind == GameRow.Kind.HEADING && left-- == 0) { SettingsPage.jump(row.name); return row.name; }
        return "none";
    }

    /** The value of the setting of that name for all mods, and how many mods have which value for theirs: "Show_background". */
    public static String spread(String name) {
        String wanted = name.replace('_', ' ');
        StringBuilder said = new StringBuilder();
        for (GameRow row : SettingsPage.rows(SettingsPage.made("General", Lunar.get(ModsWindow.window(), WINDOW_SETTINGS)), ""))
            if (row.lunar != null && row.lunar.text().equals(wanted)) said.append("all mods ").append((Object) Lunar.call(OptionsPage.option(row.lunar.component()), "getId")).append(' ').append(String.valueOf((Object) Lunar.call(OptionsPage.option(row.lunar.component()), "get"))).append("; ");
        java.util.Map<String, Integer> have = new java.util.TreeMap<>();
        Object window = ModsWindow.window();
        for (Object component : ModsWindow.list(Lunar.<List<Object>>get(Lunar.get(window, WINDOW_MODS), PAGE_CARDS))) {
            Object mod = Lunar.call(component, "getValue"), options = PAGES.computeIfAbsent(mod, ignored -> Lunar.create(Lunar.type(window, MOD_PAGE), window, mod));
            Lunar.bounds(options, 0, 0, 500, 300);
            for (OptionsPage.Row row : OptionsPage.rows(Lunar.<List<Object>>get(options, PAGE_OPTIONS), "")) if (row.text().equalsIgnoreCase(wanted) || wanted.endsWith(row.text().toLowerCase(java.util.Locale.ROOT)))
                have.merge(Lunar.call(OptionsPage.option(row.component()), "getId") + "=" + (Object) Lunar.call(OptionsPage.option(row.component()), "get"), 1, Integer::sum);
        }
        return said + "mods " + have;
    }

    /** For pictures: opens the page of the mod of that number in Lunar's list. */
    public static String mod(String number) {
        Object window = ModsWindow.window(), mod = Lunar.call(Lunar.<List<Object>>get(Lunar.get(window, WINDOW_MODS), PAGE_CARDS).get(Integer.parseInt(number)), "getValue");
        ModsWindow.show(Lunar.create(Lunar.type(window, MOD_PAGE), window, mod), 0);
        OptionsPage.reset();
        return ModsPage.id(Lunar.call(mod, MOD_DETAILS));
    }

    private static final java.util.Map<Object, Object> PAGES = new java.util.HashMap<>();
}
