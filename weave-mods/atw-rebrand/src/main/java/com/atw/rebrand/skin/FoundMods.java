package com.atw.rebrand.skin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;

/** The mods that fit a search in the Settings tab, and single settings inside them. They stand below the settings of the game, each in a row of its own. */
final class FoundMods {
    static final String HEADING = "Mods";
    /** What so many mods have, such as a scale, says nothing about which one is meant. */
    private static final int COMMON = 3;

    private FoundMods() {}

    /** A mod, or one of its settings. A click opens the mod's page, and the switch switches what the row names. */
    abstract static class Entry {
        final String id, name;
        /** The name of the mod a setting is in; empty for a mod itself. */
        final String mod;
        /** What a mod says about itself. */
        final String line;
        Search.Hit hit;

        Entry(String id, String name, String line, String mod) {
            this.id = id;
            this.name = name;
            this.line = line;
            this.mod = mod;
        }

        /** Null for a setting that is no switch: then there is only the way to it. */
        abstract Boolean on();

        abstract void flip();

        abstract void open();

        /** Why it cannot be switched, or empty. */
        String locked() { return ""; }
    }

    /** The mods that fit, then the settings inside them whose name or own words fit, each the best first. */
    static List<Entry> find(Search search, List<Entry> mods, List<Entry> inside) {
        List<Entry> found = new ArrayList<>(), settings = new ArrayList<>();
        for (Entry mod : mods) if ((mod.hit = search.fit(Search.MOD + mod.id, mod.name, mod.line)) != null) found.add(mod);
        Map<String, Integer> times = new HashMap<>();
        for (Entry setting : inside) {
            Search.Hit hit = setting.hit = search.fit(setting.id, setting.name, "");
            if (hit == null || hit.rank() / 4 > Search.WORD) continue;
            settings.add(setting);
            times.merge(setting.name.toLowerCase(Locale.ROOT), 1, Integer::sum);
        }
        settings.removeIf(setting -> times.get(setting.name.toLowerCase(Locale.ROOT)) > COMMON);
        found.sort(Comparator.comparingInt(entry -> entry.hit.rank()));
        settings.sort(Comparator.comparingInt(entry -> entry.hit.rank()));
        found.addAll(settings);
        return found;
    }

    /** then is what the page does around every click. */
    static void draw(Entry entry, float y, UnaryOperator<Page.Action> then) {
        float left = Room.start, middle = y + Columns.ROW / 2, s = Paint.s;
        Boolean on = entry.on();
        boolean hovered = Page.area(left, y, Room.right - left, Columns.ROW, then.apply(button -> entry.open()));
        Page.rect(left, y, Room.right - left, Columns.ROW, hovered ? 0xFF3C3C41 : 0xFF343435);
        float free = Columns.right() - 24;
        if (on != null) {
            boolean over = entry.locked().isEmpty() && Page.area(Columns.right() - 72, y, Room.right - Columns.right() - 72, Columns.ROW, then.apply(button -> entry.flip()));
            Columns.toggle(Columns.right(), y, on, Surface.flip(entry, on), over);
            free = Columns.right() - 100;
        }
        Paint.begin();
        Icon.RIGHT.draw(Paint.x(free), Paint.y(middle - 12), Icon.BOX * s, hovered ? Surface.TEXT : Surface.QUIET, true);
        Paint.end();
        String note = entry.locked().isEmpty() ? entry.mod : entry.locked();
        free = Columns.note(note, note, entry.name, left, free, y, entry.locked().isEmpty() ? Surface.QUIET : 0xFFFFB45E);
        Columns.name(entry.name, left, y, free);
    }
}
