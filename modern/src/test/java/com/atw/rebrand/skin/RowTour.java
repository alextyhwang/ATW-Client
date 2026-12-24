package com.atw.rebrand.skin;

import com.atw.modern.ModList;
import com.atw.modern.link.LunarMods;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Checks every setting there is, of Minecraft, the speed mods, Lunar and ours, in the running game. The driver's step "rows". */
public final class RowTour {
    private RowTour() {}

    /** Lunar answers a moment later. */
    public static String ask() {
        for (LunarMods.Mod mod : LunarMods.all()) LunarMods.options(mod.id);
        for (String group : LunarMods.GROUPS) LunarMods.options(group);
        return "asked for " + LunarMods.all().size() + " mods";
    }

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
        return "rows/cut " + said + "WRONG " + wrong.size() + " " + wrong.stream().limit(25).toList();
    }

    /** For pictures: "menu", "options" for the screen Esc opens in a world, or the number of a tab, wherever the game is. */
    public static void show(String what) {
        com.atw.modern.game.Mc.open(what.equals("menu") ? new MainMenu() : what.equals("options") ? new PauseMenu() : null);
        if (Character.isDigit(what.charAt(0))) ModsWindow.open(new MainMenu(), Integer.parseInt(what));
    }

    private static void each(Set<String> wrong) {
        for (String group : SettingsPage.groups()) for (OptionRows.Row row : SettingsPage.of(group)) one(group, row, wrong);
        for (ModList.Mod mod : ModList.ALL) for (OptionRows.Row row : OptionRows.own(mod)) one(mod.name, row, wrong);
        for (LunarMods.Mod mod : LunarMods.all()) for (OptionRows.Row row : OptionRows.lunar(mod.id)) one(mod.id, row, wrong);
    }

    private static void one(String where, OptionRows.Row row, Set<String> wrong) { check(where, row.name, ModSide.START + 24 * row.depth + Columns.LEFT, () -> OptionRows.row(row, 300), wrong); }
}
