package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** The parts of the Mods page: every mod has one, and all of them can be reached. */
class ModSectionsTest {
    private static JsonObject read(String name) throws Exception {
        try (InputStreamReader in = new InputStreamReader(ModSections.class.getResourceAsStream("/atw-rebrand/" + name), StandardCharsets.UTF_8)) { return new JsonParser().parse(in).getAsJsonObject(); }
    }

    @Test void everyModOfLunarsHasOnePlace() throws Exception {
        Set<String> mods = new TreeSet<>(), placed = new TreeSet<>();
        read("mod-texts.json").getAsJsonObject("lunar").entrySet().forEach(mod -> mods.add(mod.getKey()));
        read("mod-tabs.json").entrySet().forEach(tab -> {
            assertTrue(ModSections.NAMES.contains(tab.getKey()), tab.getKey());
            tab.getValue().getAsJsonArray().forEach(id -> assertTrue(placed.add(id.getAsString()), id + " is in two places"));
        });
        assertEquals(mods, placed);
        for (String id : mods) assertTrue(ModSections.knows(id), id);
        assertEquals("Combat", ModSections.of("cps"));
        assertEquals("HUD", ModSections.of("something_new"));
    }

    @Test void theMarkFollowsThePageDownToTheLastPart() {
        // The last three are too short to reach the top.
        float[] tops = {0, 400, 1200, 1500, 1650, 1800};
        float limit = 1450;
        int before = 0;
        Set<Integer> marked = new TreeSet<>();
        for (float at = 0; at <= limit; at++) {
            int now = ModSections.at(tops, at, limit);
            assertTrue(now == before || now == before + 1, "from " + before + " to " + now + " at " + at);
            marked.add(before = now);
        }
        assertEquals(Set.of(0, 1, 2, 3, 4, 5), marked);
        assertEquals(1, ModSections.at(tops, 400, limit), "a part at the top is the marked one");
        assertEquals(2, ModSections.at(tops, 1200, limit));
    }

    @Test void aListWithLittleOrNothingToScrollStartsAtItsFirstPart() {
        float[] tops = {0, 150, 300};
        assertEquals(0, ModSections.at(tops, 0, 0));
        for (float limit : new float[] {3, 30, 200}) {
            assertEquals(0, ModSections.at(tops, 0, limit));
            assertEquals(2, ModSections.at(tops, limit, limit));
        }
        assertEquals(0, ModSections.at(new float[] {0}, 50, 50));
    }

    @Test void thePartsKeepTheOrderOfTheBarAndASearchIsOneList() {
        ModSections<String> sections = new ModSections<>();
        List<String> mods = List.of("World a", "HUD a", "ATW a", "HUD b", "HUD c", "HUD d");
        sections.lay(mods, mod -> mod.split(" ")[0], false, 100, new Scroll());
        assertEquals(List.of("ATW", "HUD", "World"), sections.parts().stream().map(ModSections.Part::name).toList());
        assertEquals(List.of(0f, 138f, 376f), sections.parts().stream().map(ModSections.Part::top).toList());
        assertEquals(List.of("HUD a", "HUD b", "HUD c", "HUD d"), sections.parts().get(1).cards());
        sections.lay(mods, mod -> mod.split(" ")[0], true, 100, new Scroll());
        assertFalse(sections.headed());
        assertEquals(mods, sections.parts().get(0).cards());
    }

    @Test void theSearchHasRoomBesideThePartsInEveryWindow() {
        StringBuilder tight = new StringBuilder();
        for (float[] window : new float[][] {{854, 480}, {1024, 768}, {1080, 607}, {1280, 720}, {1366, 768}, {1600, 900}, {1920, 1080}, {2560, 1440}, {3024, 1890}, {3840, 2160}}) {
            Paint.s = Math.min(window[0] / 1440, window[1] / 810);
            float room = ModSections.room(ModSections.NAMES, 1187), hint = Page.width(ModSections.HINT, 21);
            if (hint > room) tight.append(window[0]).append(": ").append(hint).append(" in ").append(room).append('\n');
        }
        Paint.s = 1;
        assertEquals("", tight.toString());
    }

    @Test void aClickOnAPartMarksItAtOnceAndGlidesThere() throws Exception {
        List<String> mods = new java.util.ArrayList<>();
        for (String part : List.of("ATW", "HUD", "World")) for (int i = 0; i < 30; i++) mods.add(part + " " + i);
        ModSections<String> sections = new ModSections<>();
        Scroll scroll = new Scroll();
        Runnable frame = () -> sections.lay(mods, mod -> mod.split(" ")[0], false, 100, scroll);
        frame.run();
        assertEquals("ATW", sections.current(scroll));
        sections.go("HUD");
        float before = 0, top = sections.parts().get(1).top();
        int moving = 0;
        for (int i = 0; i < 200 && Math.abs(scroll.at() - top) > 0.5f; i++) {
            Thread.sleep(8);
            frame.run();
            assertEquals("HUD", sections.current(scroll), "no other part is marked on the way");
            assertTrue(scroll.at() >= before);
            if (scroll.at() > before && scroll.at() < top - 1) moving++;
            before = scroll.at();
        }
        assertEquals(top, scroll.at(), 0.5f);
        assertTrue(moving > 5, "it jumped: " + moving);
        // A search and its end.
        sections.lay(mods, mod -> mod.split(" ")[0], true, 100, scroll);
        assertNull(sections.current(scroll));
        scroll.reset();
        frame.run();
        assertEquals("ATW", sections.current(scroll));
    }

    @Test void aMovedCardChangesOnlyTheOrderOfItsPart() {
        List<String> cards = new java.util.ArrayList<>(List.of("w1", "h1", "w2", "w3", "h2", "w4"));
        ModSections.move(cards, card -> card.startsWith("w"), "w1", 2);
        assertEquals(List.of("w2", "h1", "w3", "w1", "h2", "w4"), cards);
        ModSections.move(cards, card -> card.startsWith("w"), "w4", 0);
        assertEquals(List.of("w4", "h1", "w2", "w3", "h2", "w1"), cards);
        ModSections.move(cards, card -> card.startsWith("h"), "h1", 99);
        assertEquals(List.of("w4", "h2", "w2", "w3", "h1", "w1"), cards);
        ModSections.move(cards, card -> card.startsWith("h"), "w1", 0);
        assertEquals(List.of("w4", "h2", "w2", "w3", "h1", "w1"), cards, "a card of another part");
    }
}
