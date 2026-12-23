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
    private static final float[][] WINDOWS = {{854, 480}, {1024, 768}, {1080, 607}, {1280, 720}, {1366, 768}, {1600, 900}, {1920, 1080}, {2560, 1440}, {3440, 1440}, {3840, 2160}};

    @AfterEach void back() { Paint.s = 1; }

    private static List<String[]> all() throws Exception {
        List<String[]> all = new ArrayList<>();
        try (InputStreamReader in = new InputStreamReader(ModAbout.class.getResourceAsStream("/atw-rebrand/mod-texts.json"), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, JsonElement> group : new JsonParser().parse(in).getAsJsonObject().entrySet())
                for (Map.Entry<String, JsonElement> mod : ((JsonObject) group.getValue()).entrySet()) all.add(new String[] {group.getKey(), mod.getKey()});
        }
        return all;
    }

    @Test void everyLineFitsItsCardInEveryWindow() throws Exception {
        for (float[] window : WINDOWS) {
            Paint.s = Math.min(window[0] / 1440, window[1] / 810);
            for (String[] mod : all()) for (int most : new int[] {2, 3}) {
                float[] size = new float[1];
                ModAbout about = ModAbout.find(mod[0], mod[1], "newer");
                List<String> rows = about.rows(ModCard.WIDTH - 16 - 85, most, size);
                String where = mod[1] + " in " + window[0] + " x " + window[1] + ": " + rows;
                assertTrue(Type.canDraw(about.line), where);
                assertTrue(rows.size() <= most, where);
                assertEquals(about.line, String.join(" ", rows), where);
                for (String row : rows) assertTrue(Page.width(row, size[0]) <= ModCard.WIDTH - 16 - 85, where);
            }
        }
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
            assertEquals("What it does", about.parts.get(0).head(), mod[1]);
            assertTrue(letters > about.line.length() * 1.5, mod[1]);
        }
    }

    @Test void ourOwnModsAreAllThereAndDifferWhereTheClientsDo() {
        for (String id : List.of("atw-overlay", "atw-levelhead", "atw-safe-walk", "nohitdelay", "rawinput", "atw-render-boost", "atw-audio-follow", "atw-rebrand")) assertNotNull(ModAbout.find("atw", id, "1.8.9"), id);
        assertTrue(keys("1.8.9").startsWith("M opens"));
        assertTrue(keys("newer").startsWith("B opens"));
        assertNull(ModAbout.find("lunar", "no_such_mod", "newer"));
    }

    private static String keys(String client) { return ModAbout.find("atw", "atw-overlay", client).parts.stream().filter(part -> part.head().startsWith("Keys")).findFirst().orElseThrow().text(); }

    @Test void aModsOwnLongTextEndsAfterAWholeWord() {
        String words = "Extraordinarily comprehensive improvements for everything imaginable concerning inventories, containers, hoppers, droppers, dispensers and furnaces in singleplayer worlds. More.";
        ModAbout about = ModAbout.of("Someone's", words);
        List<String> rows = about.rows(239, 3, new float[1]);
        assertEquals(3, rows.size());
        String shown = String.join(" ", rows);
        assertTrue(shown.endsWith("..."));
        assertTrue(words.startsWith(shown.substring(0, shown.length() - 3)) && !Character.isLetter(words.charAt(shown.length() - 3)), shown);
        assertEquals("No description", ModAbout.of("Someone's", null).line);
    }
}
