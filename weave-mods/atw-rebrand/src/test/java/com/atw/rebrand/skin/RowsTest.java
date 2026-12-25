package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Draws rows of settings of every kind, with short and long words, in windows of many sizes, and measures that no part touches another. */
class RowsTest {
    private static final float[][] WINDOWS = RowCheck.WINDOWS;
    private static final String[] NAMES = {"FOV", "Background width", "Border thickness", "Main menu music volume", "Backgrounds and text of all mods", "Show the coordinates of the block you look at, and its light"};
    private static final String[] VALUES = {"", "56", "0.50", "Unlimited", "Far, 32 chunks", "OptiFine with everything on and shaders"};

    @AfterEach void back() {
        Paint.pretended = null;
        Paint.marks = null;
        Paint.s = 1;
    }

    private static List<Paint.Mark> drawn(Runnable drawing) { return RowCheck.drawn(drawing); }

    private static String touching(List<Paint.Mark> marks, float left, float right, boolean least) { return RowCheck.touching(marks, left, right); }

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
            for (GameRow.Kind kind : GameRow.Kind.values()) for (String name : NAMES) for (String value : VALUES) for (int state = 0; state < 8; state++) {
                if (kind == GameRow.Kind.LUNAR) continue;
                GameRow row = row(kind, name, value, (state & 1) == 0, (state & 2) != 0);
                // As a search shows it: with the other word behind the name, where there is room.
                String also = (state & 4) != 0 ? "frames per second" : "";
                String found = touching(drawn(() -> Columns.also(also, () -> SettingsPage.row(row, 300))), ModSide.START, Columns.RIGHT, true);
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

    /** A font with few sizes must not make a small window shout. */
    @Test void noWordIsMuchLargerThanItsDesignAndSectionsAreNoLouderThanRows() {
        for (float[] window : WINDOWS) {
            Paint.pretended = window;
            Paint.roomy(true);
            for (float design : new float[]{Type.NOTE, Type.ROW, Type.TITLE, Type.HEAD}) {
                float size = Type.of(design);
                assertTrue(size == Type.LEAST || size <= design * Paint.s * (1.001f + Type.over(design)), design + " is " + size / Paint.s + " at " + window[0] + "x" + window[1]);
                assertTrue(size >= design * Paint.s * 0.75f, design + " is only " + size / Paint.s + " at " + window[0] + "x" + window[1]);
            }
            assertTrue(Type.of(Type.BAR) <= Type.of(Type.ROW));
        }
    }

    @Test void wordsOnTabsHaveOneSizeAndFit() {
        String[] tabs = {"Mods", "Settings", "Packs", "Shaders", "Skin", "Profiles"};
        for (float[] window : WINDOWS) {
            Paint.pretended = window;
            Paint.roomy(true);
            float size = Type.together(Type.ROW, 90 * Paint.s, tabs);
            for (String tab : tabs) assertTrue(Type.width(tab, size) <= 100 * Paint.s, tab + " at " + window[0]);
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
