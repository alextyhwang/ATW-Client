package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Draws rows of settings of every kind, with short and long words, in windows of many sizes, and measures that no part touches another. */
class RowsTest {
    /** The smallest window, the one a MacBook opens, that one at two pixels for a point, and the usual screens. */
    private static final float[][] WINDOWS = {{854, 480}, {1024, 600}, {1080, 607}, {1100, 640}, {1200, 675}, {1280, 720}, {1366, 768}, {1440, 900}, {1512, 982}, {1600, 900}, {1728, 1117}, {1920, 1080},
            {2400, 1350}, {2560, 1440}, {2880, 1800}, {3024, 1890}, {3440, 1440}, {3840, 2160}};
    private static final String[] NAMES = {"FOV", "Background width", "Border thickness", "Main menu music volume", "Backgrounds and text of all mods", "Show the coordinates of the block you look at, and its light"};
    private static final String[] VALUES = {"", "56", "0.50", "Unlimited", "Far, 32 chunks", "OptiFine with everything on and shaders"};

    @AfterEach void back() {
        Paint.pretended = null;
        Paint.marks = null;
        Paint.s = 1;
    }

    private interface Drawing { void run(); }

    private static List<Paint.Mark> drawn(Drawing drawing) {
        Paint.marks = new ArrayList<>();
        drawing.run();
        return Paint.marks;
    }

    private static String touching(List<Paint.Mark> marks, float left, float right, boolean least) {
        for (int i = 0; i < marks.size(); i++) {
            Paint.Mark a = marks.get(i);
            if (a.x() < Paint.x(left) - 1.5f || a.x() + a.width() > Paint.x(right) + 1.5f) return a.what() + " \"" + a.words() + "\" leaves the row";
            if (least && a.what().equals("text") && a.height() < Type.LEAST * 0.75f) return "small letters: " + a.words();
            for (int j = i + 1; j < marks.size(); j++) {
                Paint.Mark b = marks.get(j);
                if (Math.min(a.x() + a.width(), b.x() + b.width()) - Math.max(a.x(), b.x()) < 0.5f || Math.min(a.y() + a.height(), b.y() + b.height()) - Math.max(a.y(), b.y()) < 0.5f) continue;
                // The shadow under words, the handle on its track, and the label on its button.
                if (a.words().equals(b.words()) && Math.abs(a.x() - b.x()) < 1) continue;
                if (a.what().equals("slider") && b.what().equals("button") || a.what().equals("switch") && b.what().equals("button")) continue;
                if (a.what().equals("button") && b.what().equals("text") && b.x() >= a.x() && b.x() + b.width() <= a.x() + a.width() && b.y() >= a.y() && b.y() + b.height() <= a.y() + a.height()) continue;
                return a.what() + " \"" + a.words() + "\" touches " + b.what() + " \"" + b.words() + "\"";
            }
        }
        return null;
    }

    private static GameRow row(GameRow.Kind kind, String name, String value, boolean plain, boolean clash) {
        GameRow row = new GameRow(kind, name) {
            @Override String value() { return value; }

            @Override double share() { return 0.4; }

            @Override boolean plain() { return plain; }

            @Override boolean clash() { return clash; }

            @Override String note() { return kind == Kind.BUTTON && clash ? "Only in a world" : ""; }
        };
        row.label = value.isEmpty() ? "Open" : value;
        return row;
    }

    @Test void noPartOfASettingTouchesAnother() {
        Set<String> wrong = new TreeSet<>();
        int rows = 0;
        for (float[] window : WINDOWS) {
            Paint.pretended = window;
            Paint.roomy(true);
            for (GameRow.Kind kind : GameRow.Kind.values()) for (String name : NAMES) for (String value : VALUES) for (int state = 0; state < 4; state++) {
                if (kind == GameRow.Kind.LUNAR) continue;
                GameRow row = row(kind, name, value, (state & 1) == 0, (state & 2) != 0);
                String found = touching(drawn(() -> SettingsPage.row(row, 300)), ModSide.START, Columns.RIGHT, true);
                rows++;
                if (found != null) wrong.add((int) window[0] + "x" + (int) window[1] + " " + kind + " " + name + " / " + value + ": " + found);
            }
        }
        assertTrue(rows > 5000, "rows: " + rows);
        assertTrue(wrong.isEmpty(), wrong.size() + " rows:\n" + String.join("\n", wrong.stream().limit(40).toList()));
    }

    /** The rows Lunar has for all mods at once: name, number, slider or switch, and the button that applies it. */
    @Test void rowsWithTheirOwnButtonHaveRoomForIt() {
        for (float[] window : WINDOWS) {
            Paint.pretended = window;
            Paint.roomy(true);
            for (String name : new String[]{"Background height", "Background width", "Border thickness", "Show background"}) for (String value : new String[]{"18", "56", "0.50"}) {
                float left = ModSide.START;
                Object key = new Object();
                List<Paint.Mark> marks = drawn(() -> {
                    float from = Columns.slider(key, name, left, value, Columns.BEFORE_APPLY);
                    Columns.track(from, Columns.BEFORE_APPLY, 300, 1, false);
                    Columns.apply("Apply", 300, key, button -> { });
                    float free = Columns.reset(Columns.value(key, value, from, 300, Surface.TEXT), 300, button -> { });
                    Columns.name(name, left, 300, free);
                });
                assertNull(touching(marks, left + Columns.LEFT, Columns.RIGHT, true), window[0] + " " + name);
                assertTrue(marks.stream().anyMatch(mark -> mark.words().equals(name)), "\"" + name + "\" is cut at " + window[0]);
                assertTrue(marks.stream().anyMatch(mark -> mark.words().equals("Apply")), "Apply is cut at " + window[0]);
            }
        }
    }

    @Test void everyNameOfAListHasTheSameSizeAndEdge() {
        for (float[] window : WINDOWS) {
            Paint.pretended = window;
            Paint.roomy(true);
            Set<String> places = new TreeSet<>();
            for (GameRow.Kind kind : List.of(GameRow.Kind.SWITCH, GameRow.Kind.SLIDER, GameRow.Kind.CHOICE, GameRow.Kind.KEY, GameRow.Kind.BUTTON, GameRow.Kind.PICK))
                for (Paint.Mark mark : drawn(() -> SettingsPage.row(row(kind, "FOV", "1", true, false), 300))) if (mark.words().equals("FOV")) places.add(mark.x() + " " + mark.height());
            assertEquals(1, places.size(), window[0] + ": " + places);
            float edge = drawn(() -> SettingsPage.row(GameRow.heading("FOV", null), 300)).get(0).x();
            assertTrue(places.iterator().next().startsWith(edge + " "), "the heading begins at " + edge + ", the names at " + places);
        }
    }

    @Test void lettersAreReadableEverywhereAndSmallWordsAreNeverHalfOfTheOthers() {
        for (float[] window : WINDOWS) for (boolean options : new boolean[]{true, false}) {
            Paint.pretended = window;
            Paint.roomy(options);
            float note = Type.of(Type.NOTE), row = Type.of(Type.ROW), title = Type.of(Type.TITLE), head = Type.of(Type.HEAD);
            assertTrue(note >= Type.LEAST && note <= row && row <= title && title <= head, window[0] + ": " + note + " " + row + " " + title + " " + head);
            assertTrue(note >= row * 0.6f, window[0] + ": " + note + " beside " + row);
            assertEquals(row, Type.of(19.9f), "whatever a page asks for is one of the four");
        }
    }

    @Test void wordsOnTabsHaveOneSizeAndFit() {
        String[] tabs = {"Mods", "Settings", "Packs", "Shaders", "Skin", "Profiles"};
        for (float[] window : WINDOWS) {
            Paint.pretended = window;
            Paint.roomy(true);
            float size = Type.together(Type.ROW, 105 * Paint.s, tabs);
            for (String tab : tabs) assertTrue(Type.width(tab, size) <= 105 * Paint.s, tab + " at " + window[0]);
        }
    }

    @Test void theWindowGrowsIntoTheMarginBeforeItsPartsGetSmaller() {
        assertEquals(1, Paint.scale(1440, 810, true));
        assertEquals(1, Paint.scale(1280, 720, true), "all of its size in a window of 1280 x 720");
        assertEquals(675 / 696f, Paint.scale(1200, 675, true), 0.001f);
        assertEquals(675 / 810f, Paint.scale(1200, 675, false), 0.001f);
        assertEquals(Paint.scale(2560, 1440, false), Paint.scale(2560, 1440, true));
    }
}
