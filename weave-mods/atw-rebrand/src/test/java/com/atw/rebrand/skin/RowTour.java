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
        return "rows/cut " + said + "LUNAR " + OWN + " WRONG " + wrong.size() + " " + wrong.stream().limit(25).toList();
    }

    private static void lunar(String where, OptionsPage.Row row, Set<String> wrong) {
        // Lunar draws these itself.
        if (row.kind() == OptionsPage.Kind.OWN) { OWN.add(where + "/" + row.text()); return; }
        float left = Room.start + 24 * row.depth();
        check(where, row.text(), left + (row.kind() == OptionsPage.Kind.FOLD ? 0 : Columns.LEFT), () -> OptionsPage.row(row, 300, true, null), wrong);
    }

    private static void each(Set<String> wrong) {
        Object window = ModsWindow.window(), page = Lunar.get(window, WINDOW_SETTINGS);
        for (String group : GameRows.groups()) for (GameRow row : SettingsPage.rows(SettingsPage.made(group, page), Search.of(""))) {
            if (row.lunar != null) lunar(group, row.lunar, wrong);
            else check(group, row.name, Room.start + Columns.LEFT, () -> SettingsPage.row(row, 300), wrong);
        }
        for (AtwMod mod : AtwMod.all()) for (AtwMod.Setting row : mod.settings) check(mod.name, row.name, Room.start + Columns.LEFT, () -> AtwModPage.row(row, 300), wrong);
        for (Object component : ModsWindow.list(Lunar.<List<Object>>get(Lunar.get(window, WINDOW_MODS), PAGE_CARDS))) {
            Object mod = Lunar.call(component, "getValue"), options = PAGES.computeIfAbsent(mod, ignored -> Lunar.create(Lunar.type(window, MOD_PAGE), window, mod));
            Lunar.bounds(options, 0, 0, 500, 300);
            for (OptionsPage.Row row : OptionsPage.rows(Lunar.<List<Object>>get(options, PAGE_OPTIONS), Search.of(""))) lunar(ModsPage.id(Lunar.call(mod, MOD_DETAILS)), row, wrong);
        }
    }

    /** Writes every setting and mod there is into a file, one a line: id, name and what it says about itself. scripts/tests/search has the ids. */
    public static String list(String file) throws java.io.IOException {
        Set<String> lines = new TreeSet<>();
        Object window = ModsWindow.window(), page = Lunar.get(window, WINDOW_SETTINGS);
        for (String group : GameRows.groups()) for (GameRow row : SettingsPage.rows(SettingsPage.made(group, page), Search.of(""))) {
            if (row.lunar != null) line(lines, row.lunar);
            else if (!row.heading()) lines.add(row.id + "\t" + row.name + "\t" + row.text.replaceAll("\\s+", " "));
        }
        for (AtwMod mod : AtwMod.all()) for (AtwMod.Setting row : mod.settings) if (!row.heading()) lines.add(mod.id + "/" + row.name + "\t" + row.name + "\t" + row.text);
        for (Object component : ModsWindow.list(Lunar.<List<Object>>get(Lunar.get(window, WINDOW_MODS), PAGE_CARDS))) {
            Object mod = Lunar.call(component, "getValue"), details = Lunar.call(mod, MOD_DETAILS), options = PAGES.computeIfAbsent(mod, ignored -> Lunar.create(Lunar.type(window, MOD_PAGE), window, mod));
            lines.add("mod:" + ModsPage.id(details) + "\t" + Lunar.call(details, "getName") + "\t");
            Lunar.bounds(options, 0, 0, 500, 300);
            lines(lines, Lunar.<List<Object>>get(options, PAGE_OPTIONS), ModsPage.id(details));
        }
        java.nio.file.Files.write(java.nio.file.Path.of(file), lines);
        long bare = lines.stream().map(line -> line.split("\t")).filter(line -> Search.known(line[0], line[1]) < 2).count();
        return lines.size() + " lines, " + bare + " without words, " + lines.stream().map(line -> line.substring(line.indexOf('\t') + 1)).filter(line -> line.matches(".*\\b(Lunar|LC)\\b.*")).toList() + " name Lunar";
    }

    /** Also what is in groups that are closed. */
    private static void lines(Set<String> lines, List<Object> components, String of) {
        for (OptionsPage.Row row : OptionsPage.rows(components, Search.of(""), of)) line(lines, row);
    }

    private static void line(Set<String> lines, OptionsPage.Row row) {
        boolean part = row.kind() == OptionsPage.Kind.PART;
        if (part || row.kind() == OptionsPage.Kind.PARENT || row.kind() == OptionsPage.Kind.FOLD) lines(lines, Lunar.<List<Object>>call(row.component(), GROUP_CHILDREN), part ? row.id() : row.id().substring(0, row.id().indexOf('/')));
        if (!row.heading()) lines.add((part ? Search.MOD : "") + row.id() + "\t" + row.text() + "\t" + OptionsPage.description(row.component(), row.kind()).replaceAll("\\s+", " "));
    }

    /** For pictures: searches for "optimal_zone" on the Mods page, or on the Settings page when that is open. */
    public static String type(String words) throws ReflectiveOperationException {
        String typed = words.replace('_', ' ');
        if (Lunar.is(ModsWindow.content(), MODS_PAGE)) {
            Lunar.call(Lunar.get(ModsWindow.content(), PAGE_SEARCH), "setText", typed);
            return "mods: " + typed;
        }
        java.lang.reflect.Field field = SettingsPage.class.getDeclaredField("search");
        field.setAccessible(true);
        ((TextBox) field.get(null)).set(typed);
        return "settings: " + typed;
    }

    /** "read" reads the settings of all mods and says how long that takes; "open" and "flip" do what a click on the row of that name in the Settings search does. */
    public static String found(String what, String name) {
        long from = System.nanoTime(), worst = 0;
        if (what.equals("read")) {
            for (boolean more = true; more;) {
                long slice = System.nanoTime();
                more = ModsPage.readMore();
                worst = Math.max(worst, System.nanoTime() - slice);
            }
            return ModsPage.inside().size() + " settings in " + (System.nanoTime() - from) / 1_000_000 + " ms, the longest frame " + worst / 1_000_000 + " ms";
        }
        List<FoundMods.Entry> all = new java.util.ArrayList<>(ModsPage.mods());
        all.addAll(ModsPage.inside());
        for (FoundMods.Entry entry : all) if (entry.name.equals(name.replace('_', ' '))) {
            Boolean before = entry.on();
            if (what.equals("open")) entry.open();
            else entry.flip();
            return what + " " + entry.name + " of " + entry.mod + ": " + before + " to " + entry.on();
        }
        return "no " + name;
    }

    /** Whether Lunar passes on a click everywhere in the window, in real pixels: its bounds and those of the picture. */
    public static String bounds() {
        Object window = ModsWindow.window();
        Paint.measure();
        // Both begin at the same place, which gives Lunar's unit.
        float unit = Paint.x(Room.left - 24) / Lunar.x(window), right = (Lunar.x(window) + Lunar.width(window)) * unit, bottom = (Lunar.y(window) + Lunar.height(window)) * unit;
        String said = "clicks reach " + right + "," + bottom + " of " + Paint.x(Room.right + 24) + "," + Paint.y(Room.end + 24);
        boolean wrong = right < Paint.x(Room.right + 24) - 2 || bottom < Paint.y(Room.end + 24) - 2;
        Paint.measure();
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
        for (GameRow row : SettingsPage.rows(SettingsPage.made("General", Lunar.get(ModsWindow.window(), WINDOW_SETTINGS)), Search.of("")))
            if (row.lunar != null && row.lunar.text().equals(wanted)) said.append("all mods ").append((Object) Lunar.call(OptionsPage.option(row.lunar.component()), "getId")).append(' ').append(String.valueOf((Object) Lunar.call(OptionsPage.option(row.lunar.component()), "get"))).append("; ");
        java.util.Map<String, Integer> have = new java.util.TreeMap<>();
        Object window = ModsWindow.window();
        for (Object component : ModsWindow.list(Lunar.<List<Object>>get(Lunar.get(window, WINDOW_MODS), PAGE_CARDS))) {
            Object mod = Lunar.call(component, "getValue"), options = PAGES.computeIfAbsent(mod, ignored -> Lunar.create(Lunar.type(window, MOD_PAGE), window, mod));
            Lunar.bounds(options, 0, 0, 500, 300);
            for (OptionsPage.Row row : OptionsPage.rows(Lunar.<List<Object>>get(options, PAGE_OPTIONS), Search.of(""))) if (row.text().equalsIgnoreCase(wanted) || wanted.endsWith(row.text().toLowerCase(java.util.Locale.ROOT)))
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
