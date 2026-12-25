package com.atw.rebrand.skin;

import com.atw.modern.ModList;
import com.atw.modern.link.LunarMods;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Checks every setting there is, of Minecraft, the speed mods, Lunar and ours, in the running game. The driver's step "rows". */
public final class RowTour {
    private RowTour() {}

    /** Lunar answers a moment later, and the line to it holds 40 questions. So ask again after a second until nothing is missing. */
    public static String ask() {
        List<String> ids = new java.util.ArrayList<>(LunarMods.GROUPS);
        for (LunarMods.Mod mod : LunarMods.all()) {
            ids.add(mod.id);
            for (LunarMods.Mod child : mod.children) ids.add(child.id);
        }
        int missing = 0;
        for (String id : ids) if (LunarMods.options(id) == null && ++missing == 35) break;
        return ids.size() + " mods and groups, " + (missing == 35 ? "35 or more" : missing) + " to come";
    }

    private static int rows, cut;

    private static void check(String where, String name, float left, Runnable drawing, Set<String> wrong) {
        List<Paint.Mark> marks = RowCheck.drawn(drawing);
        String found = RowCheck.touching(marks, left, Columns.right());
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
                Paint.measure();
                each(wrong);
                said.append((int) window[0]).append(':').append(rows).append('/').append(cut).append(' ');
            }
        } finally {
            Page.mouseX = x;
            Paint.pretended = null;
            Paint.marks = null;
            Paint.measure();
        }
        return "rows/cut " + said + "WRONG " + wrong.size() + " " + wrong.stream().limit(25).toList();
    }

    /** Writes every setting and mod there is into a file, one a line: id, name and what it says about itself. scripts/tests/search has the ids. */
    public static String list(String file) throws java.io.IOException {
        Set<String> lines = new TreeSet<>();
        for (String group : SettingsPage.groups()) for (OptionRows.Row row : SettingsPage.of(group)) line(lines, row);
        for (ModList.Mod mod : ModList.ALL) for (OptionRows.Row row : OptionRows.own(mod)) line(lines, row);
        for (OptionRows.Row row : OptionRows.own(ModList.MINIMAP)) line(lines, row);
        for (LunarMods.Mod mod : LunarMods.all()) {
            lines.add("mod:" + mod.id.toLowerCase(java.util.Locale.ROOT) + "\t" + mod.name + "\t" + mod.words);
            for (OptionRows.Row row : OptionRows.lunar(mod.id)) line(lines, row);
            for (LunarMods.Mod child : mod.children) for (OptionRows.Row row : OptionRows.lunar(child.id)) line(lines, row);
        }
        java.nio.file.Files.write(java.nio.file.Path.of(file), lines);
        long bare = lines.stream().map(line -> line.split("\t")).filter(line -> Search.known(line[0], line[1]) < 2).count();
        return lines.size() + " lines, " + bare + " without words, " + lines.stream().map(line -> line.substring(line.indexOf('\t') + 1)).filter(line -> line.matches(".*\\b(Lunar|LC)\\b.*")).toList() + " name Lunar";
    }

    private static void line(Set<String> lines, OptionRows.Row row) {
        if (row.kind == OptionRows.Kind.HEADING) return;
        lines.add(row.id + "\t" + row.name + "\t" + (row.setting != null ? row.setting.text() : row.text).replaceAll("\\s+", " "));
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

    private static void one(String where, OptionRows.Row row, Set<String> wrong) { check(where, row.name, Room.start + 24 * row.depth + Columns.LEFT, () -> OptionRows.row(row, 300), wrong); }

    /** For the driver: real pixels for one of the design in the window as it is. */
    public static float scale() {
        Paint.measure();
        return Paint.s;
    }
}
