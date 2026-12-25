package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** The search of settings and mods. scripts/tests/search_test.cpp asks the launcher's the same questions. */
class SearchTest {
    private static final Path FILE = Path.of("../../scripts/tests/search/questions.json");

    /** What is found, the best first, each as "id" or "id: the other word". */
    private static List<String> asked(JsonArray things, String typed) {
        record Found(String id, Search.Hit hit) {}
        return Search.rows(typed, search -> {
            List<Found> found = new ArrayList<>();
            for (JsonElement each : things) {
                JsonArray thing = each.getAsJsonArray();
                Search.Hit hit = search.fit(thing.get(0).getAsString(), thing.get(1).getAsString(), thing.get(2).getAsString());
                if (hit != null) found.add(new Found(thing.get(0).getAsString(), hit));
            }
            found.sort(Comparator.comparingInt(each -> each.hit.rank()));
            return found;
        }).stream().map(each -> each.hit.also().isEmpty() ? each.id : each.id + ": " + each.hit.also()).toList();
    }

    /** With -Datw.answers=true the file gets the answers of now. Read them before they are kept. */
    @Test void everyQuestionHasItsAnswer() throws Exception {
        JsonObject file = new JsonParser().parse(Files.readString(FILE)).getAsJsonObject();
        JsonArray things = file.getAsJsonArray("things");
        Map<String, List<String>> now = new TreeMap<>(), then = new TreeMap<>();
        for (Map.Entry<String, JsonElement> each : file.getAsJsonObject("questions").entrySet()) {
            List<String> wanted = new ArrayList<>();
            each.getValue().getAsJsonArray().forEach(answer -> wanted.add(answer.getAsString()));
            then.put(each.getKey(), wanted);
            now.put(each.getKey(), asked(things, each.getKey()));
        }
        if (Boolean.getBoolean("atw.answers")) {
            JsonObject answers = new JsonObject();
            now.forEach((question, answer) -> answers.add(question, new GsonBuilder().create().toJsonTree(answer)));
            file.add("questions", answers);
            Files.writeString(FILE, file(file));
        } else assertEquals(then, now);
        assertTrue(now.size() > 50);
    }

    /** One thing or question a line. */
    private static String file(JsonObject file) {
        StringBuilder text = new StringBuilder("{\n  \"things\": [");
        String next = "\n    ";
        for (JsonElement thing : file.getAsJsonArray("things")) { text.append(next).append(thing.toString().replace("\",\"", "\", \"")); next = ",\n    "; }
        text.append("\n  ],\n  \"questions\": {");
        next = "\n    ";
        for (Map.Entry<String, JsonElement> each : file.getAsJsonObject("questions").entrySet()) {
            text.append(next).append('"').append(each.getKey()).append("\": ").append(each.getValue().toString().replace("\",\"", "\", \""));
            next = ",\n    ";
        }
        return text.append("\n  }\n}\n").toString();
    }

    private static Search.Hit hit(String typed, String id, String name, String text) { return Search.of(typed).fit(id, name, text); }

    @Test void theBestComesFirst() {
        String id = "options.renderDistance";
        int begins = hit("render", id, "Render distance", "").rank(), contains = hit("distance", id, "Render distance", "").rank(), word = hit("chunks", id, "Render distance", "").rank(),
                term = hit("radius", "x/fogDistance", "Fog distance", "").rank(), text = hit("frames", "x/y", "Other", "Fewer frames.").rank();
        assertTrue(begins < contains && contains < word && word < term && term < text, begins + " " + contains + " " + word + " " + term + " " + text);
        assertTrue(hit("zoom", "", "Zoom", "").rank() < hit("zoom", "", "Zoom level", "").rank(), "the whole name");
        assertNull(hit("frames chunks", "x/y", "Other", "Fewer frames."), "every word has to fit");
        assertNull(hit("lag", "x/y", "Other", "Shows a flag."), "a sentence is only searched by the beginnings of its words");
        assertEquals("", hit("render", id, "Render distance", "").also());
        assertEquals("chunks", hit("chunks", id, "Render distance", "").also());
        assertTrue(Search.of("  ").empty());
        assertNotNull(hit("", id, "Render distance", ""));
    }

    @Test void aMistakeCountsOnlyWhenNothingFits() {
        List<String> names = List.of("Sprint", "Spring", "Crosshair");
        assertEquals(List.of("Sprint"), found(names, "sprint"));
        assertEquals(List.of("Spring"), found(names, "spring"));
        assertEquals(List.of("Sprint", "Spring"), found(names, "sprinx"), "both are one letter away");
        for (String typed : List.of("crosshiar", "croshair", "crosshaur", "crossshair", "crosz", "rcosshair", "ross hair")) assertEquals(List.of("Crosshair"), found(names, typed), typed);
        assertEquals(List.of(), found(names, "crahsair"), "two mistakes");
        assertEquals(List.of(), found(names, "crxs"), "too short to guess");
        assertEquals(List.of("Chat"), found(List.of("Chat"), "chatz"));
        assertEquals(List.of(), found(List.of("Save chats"), "chams"), "a word that is known elsewhere is no mistake");
    }

    private static List<String> found(List<String> names, String typed) { return Search.rows(typed, search -> names.stream().filter(name -> search.fit("", name, "") != null).toList()); }

    @Test void whatBelongsTogetherStaysTogether() {
        // The first letter is the level, the number the rank.
        List<String> rows = List.of("0 Video", "1 9 a", "2 3 below a", "1 5 b", "0 Sounds", "1 4 c", "1 1 d");
        List<String> sorted = Search.sorted(rows, row -> row.charAt(0) - '0', row -> row.charAt(0) == '0' ? 99 : row.charAt(2) - '0');
        assertEquals(List.of("0 Sounds", "1 1 d", "1 4 c", "0 Video", "1 9 a", "2 3 below a", "1 5 b"), sorted);
        assertEquals(List.of("1 1 x", "1 2 y", "0 Head", "1 3 z"), Search.sorted(List.of("1 2 y", "1 1 x", "0 Head", "1 3 z"), row -> row.charAt(0) - '0', row -> row.charAt(0) == '0' ? 99 : row.charAt(2) - '0'));
    }

    @Test void termsOfANameHaveOtherWordsInEveryLanguage() {
        assertEquals(List.of("show", "background", "color"), Search.parts("showBackgroundColors"));
        assertEquals(List.of("bed", "status", "entity", "box", "glass", "f3"), Search.parts("Beds status, entities/boxes glass F3"));
        assertEquals("colour", hit("colour", "cps/backgroundColor", "Hintergrundfarbe", "").also());
        assertTrue(Search.known("cps/backgroundColor", "") >= 2);
        assertEquals(0, Search.known(Search.MOD + "background", "Background"), "a mod has only its own");
        assertEquals("volume", hit("volume", "sound_changer/minecraft:x", "Hit", "").also());
    }

    /** A thousand settings, looked at in every frame while somebody types. */
    @Test void typingStaysFast() {
        String[] typed = {"", "c", "ch", "chu", "chun", "chunk", "chunks", "chunks d"};
        List<Long> took = new ArrayList<>();
        for (int round = 0; round < 40; round++) for (String each : typed) {
            long from = System.nanoTime();
            Search.rows(each, search -> {
                List<Integer> found = new ArrayList<>();
                for (int i = 0; i < 1000; i++) if (search.fit("general/backgroundChunk" + i, "Background chunk " + i, "What it does for the chunks in view.") != null) found.add(i);
                return found;
            });
            took.add(System.nanoTime() - from);
        }
        // Other programs on the computer make single ones slow.
        took.sort(null);
        long usual = took.get(took.size() / 2);
        assertTrue(usual < 10_000_000, "a search takes " + usual / 1000 + " us");
        System.out.println("A search of 1000 settings: " + usual / 1000 + " us");
    }
}
