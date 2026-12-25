package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The words in res/mod-texts.json as the Mods page uses them. */
class ModAboutTest {
    /** Width and height of windows, from the smallest one Minecraft opens to 4K. */

    @AfterEach void back() {
        Paint.pretended = null;
        Paint.s = 1;
    }

    private static List<String[]> all() throws Exception {
        List<String[]> all = new ArrayList<>();
        try (InputStreamReader in = new InputStreamReader(ModAbout.class.getResourceAsStream("/atw-rebrand/mod-texts.json"), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, JsonElement> group : new JsonParser().parse(in).getAsJsonObject().entrySet())
                for (Map.Entry<String, JsonElement> mod : ((JsonObject) group.getValue()).entrySet()) all.add(new String[] {group.getKey(), mod.getKey()});
        }
        return all;
    }

    @Test void everyLineFitsItsCardInOneRowInEveryWindow() throws Exception {
        java.util.Set<String> long_ = new java.util.TreeSet<>();
        for (float[] window : RowCheck.WINDOWS) {
            Paint.pretended = window;
            Paint.measure();
            // The smallest windows cut a line with dots.
            if (Room.card() < 336) continue;
            for (String[] mod : all()) {
                String line = ModAbout.find(mod[0], mod[1], "newer").line;
                assertTrue(Type.canDraw(line), mod[1]);
                if (Page.width(line, Type.NOTE) > ModCard.lineRoom()) long_.add(line);
            }
        }
        assertTrue(long_.isEmpty(), long_.size() + " too long:\n" + String.join("\n", long_));
    }

    /** With its switch, and in its short form where it has one. */
    @Test void noNameIsCutOnACard() throws Exception {
        java.util.Set<String> long_ = new java.util.TreeSet<>();
        for (float[] window : RowCheck.WINDOWS) {
            Paint.pretended = window;
            Paint.measure();
            if (Room.card() < 344) continue;
            for (String[] mod : all()) {
                ModAbout about = ModAbout.find(mod[0], mod[1], "newer");
                float room = ModCard.nameRoom(true) - (mod[0].equals("atw") ? 12 : 0);
                if (Page.width(about.name, Type.ROW) > room && (about.brief.isEmpty() || Page.width(about.brief, Type.ROW) > room)) long_.add(about.name);
            }
        }
        assertTrue(long_.isEmpty(), long_.toString());
    }

    @Test void everyModHasALongerTextInLettersThePageCanDraw() throws Exception {
        for (String[] mod : all()) for (String client : new String[] {"1.8.9", "newer"}) {
            ModAbout about = ModAbout.find(mod[0], mod[1], client);
            int letters = 0;
            for (ModAbout.Part part : about.parts) {
                letters += part.text().length();
                assertTrue(Type.canDraw(part.text()), mod[1] + ": " + part.text());
            }
            assertFalse(about.name.isEmpty() || about.parts.isEmpty(), mod[1]);
            assertEquals("", about.parts.get(0).head(), mod[1]);
            assertTrue(letters > about.line.length(), mod[1]);
        }
    }

    @Test void ourOwnModsAreAllThereAndDifferWhereTheClientsDo() {
        for (String id : List.of("minimap", "atw-outlines", "atw-aim", "atw-paths", "atw-alerts", "atw-levelhead", "atw-safe-walk", "nohitdelay", "atw-feel", "rawinput", "atw-render-boost", "atw-audio-follow", "atw-rebrand")) assertNotNull(ModAbout.find("atw", id, "1.8.9"), id);
        assertTrue(keys("1.8.9").startsWith("M opens"));
        assertTrue(keys("newer").startsWith("B opens"));
        assertNull(ModAbout.find("lunar", "no_such_mod", "newer"));
    }

    private static String keys(String client) { return ModAbout.find("atw", "minimap", client).parts.stream().filter(part -> part.head().startsWith("Keys")).findFirst().orElseThrow().text(); }

    @Test void aModWithoutWordsOfOursStillHasALine() {
        assertEquals("First sentence.", ModAbout.of("Someone's", "First \u00a7lsentence. More.").line);
        assertEquals("No description", ModAbout.of("Someone's", null).line);
    }

    @Test void theWordsHaveRoomBesideTheSettings() throws Exception {
        java.util.Set<String> long_ = new java.util.TreeSet<>();
        for (float[] window : new float[][] {{1280, 720}, {1920, 1080}, {2560, 1440}, {2400, 1560, 2}}) {
            Paint.pretended = window;
            Paint.measure();
            for (String[] mod : all()) for (String client : new String[] {"1.8.9", "newer"}) if (!ModSide.fits(ModAbout.find(mod[0], mod[1], client).add("", mod[1].equals("minimap") ? "Modified by ATW Overlay" : ""))) long_.add(mod[1] + " " + client + " " + window[1]);
        }
        assertTrue(long_.isEmpty(), long_.toString());
    }

    @Test void anOptionHasItsOwnPictureAndWords() {
        ModAbout map = ModAbout.find("atw", "minimap", "newer"), outlines = ModAbout.find("atw", "atw-outlines", "newer");
        assertEquals("overlay-map", map.picture(""));
        assertEquals("overlay-big", map.picture("Big map zoom"));
        assertEquals("overlay-outlines", outlines.picture("Invisible players"));
        assertFalse(outlines.option("Invisible players", null).isEmpty());
        assertEquals("Its own.", outlines.option("Invisible players", "Its own."));
    }
}
