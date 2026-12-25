package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The few sizes of our pages: which window takes which, that a page is the same picture at each, and that nothing in it is between two GUI pixels. */
class RoomTest {
    @AfterEach void back() {
        Paint.pretended = null;
        Paint.marks = null;
        Paint.edges = null;
        Paint.s = 1;
    }

    private static void window(float... size) {
        Paint.pretended = size;
        Paint.measure();
    }

    @Test void everyWindowHasItsSize() {
        float[][] windows = {{854, 480, 1, 2}, {1200, 780, 1, 2}, {1280, 720, 1, 2}, {1366, 768, 1, 2}, {1600, 900, 1, 2}, {1680, 1050, 1, 2}, {1920, 1080, 1, 3}, {1920, 1200, 1, 3}, {2560, 1440, 1, 4}, {3440, 1440, 1, 4},
                {3840, 2160, 1, 6}, {5120, 2880, 1, 8}, {7680, 4320, 1, 12},
                // With a title bar, and with the taskbar too.
                {1920, 1017, 1, 3}, {1920, 1001, 1, 3}, {2560, 1421, 1, 4}, {2560, 1377, 1, 4}, {2560, 1361, 1, 4}, {3840, 2081, 1, 6},
                // A MacBook, whose screen has two pixels for a point: two points for a GUI pixel, fewer only in a tiny window.
                {1708, 960, 2, 3}, {2400, 1350, 2, 4}, {2400, 1560, 2, 4}, {3024, 1890, 2, 5}, {1600, 900, 2, 2}};
        for (float[] each : windows) assertEquals((int) each[3], Room.cell(each[0], each[1], each[2]), RowCheck.name(each) + " " + each[2]);
    }

    @Test void aLargerWindowNeverHasASmallerSize() {
        for (float scale : new float[] {1, 1.5f, 2}) {
            int last = 0;
            for (float wide = 400; wide < 6000; wide += 7) {
                int cell = Room.cell(wide, wide * 0.6f, scale);
                assertTrue(cell >= last && cell >= Room.LEAST && cell <= Room.MOST, wide + ": " + cell);
                last = cell;
            }
        }
    }

    /** A hand that drags the edge trembles. */
    @Test void draggingTheEdgeChangesTheSizeOnceAndNotBack() {
        for (float scale : new float[] {1, 2}) for (float limit = 1000; limit < 3600; limit++) {
            if (Room.cell(limit, 4000, scale) == Room.cell(limit - 1, 4000, scale)) continue;
            window(limit - 60, 4000, scale);
            int changes = 0;
            float before = Paint.s;
            for (int step = 0; step < 400; step++) {
                window(limit - 60 + step * 0.3f + (step % 4 < 2 ? 0 : 9), 4000, scale);
                if (Paint.s != before) changes++;
                before = Paint.s;
            }
            assertEquals(1, changes, "around " + limit);
        }
    }

    @Test void theNextWindowDoesNotRememberTheLast() {
        window(1790, 1200);
        window(3840, 2160);
        assertEquals(3, Paint.s);
        window(1805, 1200);
        assertEquals(1.5f, Paint.s);
    }

    @Test void thePageFitsIntoEveryWindowAndIsNeverSmallerThanItNeedsToBe() {
        for (float[] each : RowCheck.WINDOWS) {
            window(each);
            String where = RowCheck.name(each) + " at " + Paint.cell();
            assertTrue(Paint.x(Room.left - 24) >= 0 && Paint.x(Room.right + 24) <= each[0], where);
            assertTrue(Paint.y(Room.top - 98) >= 6 * Paint.cell() && Paint.y(Room.end + 32) <= each[1] - 5 * Paint.cell(), where);
            for (float edge : new float[] {Room.left, Room.right, Room.start, Room.side}) assertEquals(0, edge % 2, where);
            for (float edge : new float[] {Room.top, Room.end, Room.list}) assertEquals(1, edge % 2, where);
            assertTrue(Room.view >= 200, where + ": " + Room.view);
        }
    }

    @Test void theUsualScreensShowTheSamePictureWithThreeCards() {
        for (float[] each : new float[][] {{1280, 720}, {1920, 1080}, {2560, 1440}, {3840, 2160}}) {
            window(each);
            assertArrayEquals(new float[] {192, 1056, 171, 713}, new float[] {Room.left, Room.width, Room.top, Room.end}, RowCheck.name(each));
        }
        for (float[] each : RowCheck.WINDOWS) {
            window(each);
            assertEquals(each[0] / Paint.cell() < 552 ? 2 : 3, Room.columns(), RowCheck.name(each));
        }
    }

    private static GameRow row(GameRow.Kind kind, String value) {
        GameRow row = new GameRow(kind, "Background width") {
            @Override String value() { return value; }

            @Override double share() { return 0; }

            @Override boolean plain() { return false; }

            @Override boolean clash() { return kind == Kind.KEY; }
        };
        row.label = "Open";
        return row;
    }

    /** What can be drawn without a game. */
    private static Map<String, Runnable> pages() throws Exception {
        Map<String, Runnable> pages = new LinkedHashMap<>();
        Page.Action none = button -> { };
        pages.put("frame", () -> Room.frame(new String[] {"Mods", "Settings", "Packs", "Shaders", "Skin", "Profiles"}, 1, none, none));
        for (boolean own : new boolean[] {true, false}) pages.put("Esc menu " + own, () -> HudMenu.draw(true, own, "Advancements", true, none));
        pages.put("quit", () -> QuitBox.draw(() -> { }, () -> { }));
        pages.put("ask", () -> AskBox.draw("play.a-server-with-a-very-long-name-of-many-letters.example.net", List.of("Another server wants you to join"), "Stay", "Join", () -> { }, () -> { }));
        pages.put("loading", Loading::track);
        pages.put("groups", () -> SettingsSide.draw(SettingsSide.ALL, 2, null, none));
        for (GameRow.Kind kind : GameRow.Kind.values()) if (kind != GameRow.Kind.LUNAR) for (String value : new String[] {"56", "Far, 32 chunks"}) pages.put("row " + kind + value, () -> SettingsPage.row(row(kind, value), Room.list + 64));
        List<String> names = ModSections.NAMES;
        ModSections<String> sections = new ModSections<>();
        Scroll scroll = new Scroll();
        pages.put("sections", () -> {
            sections.lay(names, name -> name, false, 100, scroll);
            sections.bar(names, Room.right - 60, scroll, () -> { }, () -> { });
        });
        ModCard card = new ModCard();
        card.icon = "fps";
        card.name = "Armor Status";
        card.about = ModAbout.of("Armor Status", "Shows your armor and its wear");
        card.state = "";
        card.switchable = card.ours = true;
        card.key = card.toggle = card;
        for (int i = 0; i < 3; i++) {
            int at = i;
            pages.put("card " + i, () -> card.draw(Room.left + (Room.card() + Room.GAP) * at, Room.list + 36 + ModCard.STEP, ModCard.HEIGHT, false, true, false));
        }
        pages.put("small", () -> Page.small("Open folder", Room.right - 154, Room.top + 8, 146, false, "x", none));
        pages.put("choices", () -> Page.segments(new String[] {"Low", "Medium", "High"}, 1, Room.right - 278, Room.top + 8, 270, 36, Type.NOTE, true, "levels", none));
        pages.put("filters", () -> Page.filters(List.of("Game", "HUD", "Notifications", "Cosmetics", "All mods", "Minecraft"), 1, Room.left + 324, Room.right - 8, none));
        return pages;
    }

    /** One real pixel is not enough to see, but it adds up. */
    @Test void aPageIsTheSamePictureAtEverySizeAndOnWholeGuiPixels() throws Exception {
        Set<String> wrong = new TreeSet<>();
        for (Map.Entry<String, Runnable> page : pages().entrySet()) {
            List<float[]> first = null;
            for (int cell = Room.LEAST; cell <= Room.MOST; cell++) {
                window(640 * cell, 360 * cell);
                assertEquals(cell, Paint.cell());
                Paint.edges = new ArrayList<>();
                Paint.marks = new ArrayList<>();
                page.getValue().run();
                // The question comes up slowly.
                for (int again = 0; Paint.edges.isEmpty() && again < 50; again++) {
                    Thread.sleep(4);
                    page.getValue().run();
                }
                for (Paint.Mark mark : Paint.marks) {
                    // The words of large buttons and the name above them are on real pixels: they only have to be in the middle, which largeButtonsHaveLargeWords looks at.
                    if (mark.what().equals("logo") || mark.what().equals("text") && mark.height() == Type.capitals(Type.of(Type.BUTTON))) continue;
                    Paint.edges.add(new float[] {mark.x(), mark.y(), mark.what().equals("text") ? mark.x() : mark.x() + mark.width(), mark.y() + mark.height()});
                }
                assertFalse(Paint.edges.isEmpty(), page.getKey());
                for (float[] edge : Paint.edges) for (int i = 0; i < 4; i++) edge[i] /= cell;
                for (float[] edge : Paint.edges) for (int i = 0; i < 4; i++) {
                    if (Math.abs(edge[i] - Math.round(edge[i])) > 0.02f) wrong.add(page.getKey() + " at " + cell + ": " + "left top right end".split(" ")[i] + " " + java.util.Arrays.toString(edge));
                }
                if (first == null) first = Paint.edges;
                else if (first.size() != Paint.edges.size()) wrong.add(page.getKey() + " has other parts at " + cell);
                else for (int n = 0; n < first.size(); n++) for (int i = 0; i < 4; i++) if (Math.abs(first.get(n)[i] - Paint.edges.get(n)[i]) > 0.02f) wrong.add(page.getKey() + " moved at " + cell + ": " + java.util.Arrays.toString(first.get(n)) + " to " + java.util.Arrays.toString(Paint.edges.get(n)));
                Paint.edges = null;
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + ":\n" + String.join("\n", wrong.stream().limit(60).toList()));
    }

    @Test void largeButtonsHaveLargeWords() {
        for (float[] each : RowCheck.WINDOWS) {
            window(each);
            String where = RowCheck.name(each);
            float size = Type.of(Type.BUTTON);
            // Between a row and a third more, and a tad smaller than a whole size.
            float whole = size + 0.5f, less = 1 - Type.capitals(size) / Type.capitals(whole);
            assertEquals(0, whole % Type.GRID, where);
            assertTrue(whole >= Type.of(Type.ROW) * 5 / 4 && whole <= Type.of(Type.ROW) * 3 / 2 && less > 0.05f && less < 0.1f, where + ": " + size + ", " + less);
            List<Paint.Mark> marks = RowCheck.drawn(() -> HudMenu.draw(true, true, "Advancements", false, button -> { }));
            for (String word : new String[] {"Back to Game", "Mods", "Settings", "Save and Quit to Title"}) {
                Paint.Mark text = marks.stream().filter(mark -> mark.what().equals("text") && mark.words().equals(word)).reduce((shadow, letters) -> letters).orElseThrow(() -> new AssertionError(word + " is cut in " + where));
                Paint.Mark face = marks.stream().filter(mark -> mark.what().equals("button") && mark.x() <= text.x() && mark.x() + mark.width() >= text.x() + text.width() && mark.y() <= text.y() && mark.y() + mark.height() >= text.y() + text.height()).findFirst().orElseThrow(() -> new AssertionError(word + " is beside its button in " + where));
                assertEquals(face.y() + face.height() / 2, text.y() + text.height() / 2, 1.01f, word + " in " + where);
                assertEquals(face.x() + face.width() / 2, text.x() + text.width() / 2, size / Type.GRID + 1, word + " in " + where);
            }
        }
    }

    /** From the main menu to a screen of Minecraft's, whose buttons follow the GUI scale, and back. */
    @Test void theMenuIsAsLargeAfterAnotherScreen() {
        for (float[] each : new float[][] {{1280, 720, 1}, {1920, 1080, 1}, {2560, 1440, 1}, {3024, 1964, 2}, {2400, 1560, 2}, {1512, 982, 1}}) for (int scale = 1; scale <= 8; scale++) {
            window(each);
            String where = RowCheck.name(each) + " " + each[2] + " after a GUI scale of " + scale;
            float size = Paint.s;
            float[] first = MainMenu.area(MainMenu.FIRST);
            Paint.open();
            GameButtons.scale(20, scale);
            Paint.close();
            assertEquals(size, Paint.s, where);
            // Lunar lays the menu out before anything asks for the size again.
            assertArrayEquals(first, MainMenu.area(MainMenu.FIRST), where);
        }
    }

    /** The end of an address says whose it is. */
    @Test void aQuestionShowsAWholeAddress() throws Exception {
        String address = "play.a-server-with-a-very-long-name-of-many-letters.example.net";
        for (float[] each : RowCheck.WINDOWS) {
            window(each);
            String where = RowCheck.name(each);
            assertEquals(address, String.join("", AskBox.wrap(address)), where);
            List<Paint.Mark> marks = RowCheck.drawn(() -> AskBox.draw(address, List.of(), "Cancel", "Join", () -> { }, () -> { }));
            // It comes up slowly.
            for (int again = 0; marks.isEmpty() && again < 50; again++) {
                Thread.sleep(4);
                marks = RowCheck.drawn(() -> AskBox.draw(address, List.of(), "Cancel", "Join", () -> { }, () -> { }));
            }
            assertTrue(marks.stream().anyMatch(mark -> mark.words().equals("Cancel")), where);
            assertNull(RowCheck.touching(marks, 720 - 178 + 24, 720 + 178 - 24), where);
        }
    }

    /** The letters of large buttons are smaller by what is between their strokes, so all strokes stay equally thick, on whole pixels. */
    @Test void tightLettersKeepTheirStrokes() {
        for (int cell : new int[] {3, 4, 5, 7, 8}) for (String word : new String[] {"H", "E", "T", "m", "n", "h", "u"}) {
            java.awt.image.BufferedImage whole = Type.raster(word, 8 * cell), tight = Type.raster(word, 8 * cell - 0.5f);
            for (java.awt.image.BufferedImage image : new java.awt.image.BufferedImage[] {whole, tight}) for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int alpha = image.getRGB(x, y) >>> 24;
                assertTrue(alpha == 0 || alpha == 255, word + " is blurred at " + cell);
            }
            assertEquals(strokes(whole), strokes(tight), word + " at " + cell);
            assertTrue(Type.width("Singleplayer", 8 * cell - 0.5f) < Type.width("Singleplayer", 8 * cell) * 0.96f);
        }
    }

    /** The shortest runs across and down: how thick the strokes are. */
    private static List<Integer> strokes(java.awt.image.BufferedImage image) {
        int across = 999, down = 999;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0, run = 0; x < image.getWidth(); x++) {
            if (image.getRGB(x, y) >>> 24 != 0) run++;
            else { if (run > 0) across = Math.min(across, run); run = 0; }
        }
        for (int x = 0; x < image.getWidth(); x++) for (int y = 0, run = 0; y < image.getHeight(); y++) {
            if (image.getRGB(x, y) >>> 24 != 0) run++;
            else { if (run > 0) down = Math.min(down, run); run = 0; }
        }
        return List.of(across, down);
    }

    @Test void theTabsAndTheirWordsFit() {
        String[] tabs = {"Mods", "Settings", "Packs", "Shaders", "Skin", "Profiles"};
        for (float[] each : RowCheck.WINDOWS) {
            window(each);
            List<Paint.Mark> marks = RowCheck.drawn(() -> Room.frame(tabs, 0, button -> { }, button -> { }));
            assertNull(RowCheck.touching(marks, Room.left, Room.right), RowCheck.name(each));
            for (String tab : tabs) assertTrue(marks.stream().anyMatch(mark -> mark.words().equals(tab)), tab + " is cut at " + RowCheck.name(each));
        }
    }

    @Test void theLauncherTakesTheSameSizeAndDrawsTheSamePicture() throws IOException {
        String launcher = Files.readString(Path.of("../../src/launch/launchshow.cpp"));
        for (String part : new String[] {"kLeast = " + Room.LEAST, "kMost = " + Room.MOST, "wide / 600, tall / 333", "wide >= cell * 540 && tall >= cell * 320", "kMark = " + Room.MARK, "kName = " + (int) Room.NAME, "kWords = " + (int) Room.WORDS,
                "kTrack = " + (int) Room.TRACK, "kTrackWide = " + (int) Room.TRACK_WIDE, "kBarHigh = " + (int) Room.BAR_HIGH, "kLetters = " + 2 * Type.GRID, "game.height() - 52 * s"}) assertTrue(launcher.contains(part), part);
    }

    /** On the Mac each surface says what its colors mean. With another answer than the game's all of them jump where the menu takes over, and no saved picture shows it. */
    @Test void onTheMacFilmLauncherAndGameMeanTheSameColors() throws IOException {
        String launcher = Files.readString(Path.of("../../src/launch/launchshow.cpp")), film = Files.readString(Path.of("../../src/launch/film_mac.mm"));
        assertTrue(film.contains("layer.colorspace = over.window.colorSpace.CGColorSpace"), "the film takes its window's colors");
        assertTrue(launcher.replaceAll("\\s+", " ").contains("if (QVersionNumber::fromString(gameVersion) >= QVersionNumber(26, 2)) MacDesktop::standardColors(this)"), "the window takes the game's");
    }
}
