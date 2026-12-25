package com.atw.rebrand.marks;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.rebrand.look.Account;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/** Asking, remembering and failing, with a made-up clock and service. */
class MarksTest {
    private long now = 1_000_000;
    private final List<String> said = new ArrayList<>();
    private final Set<UUID> there = new HashSet<>();
    private AtwService.Ear ear;
    private boolean offline;
    private int calls, hungUp;
    private final AtwService service = new AtwService(this::call, account -> null, () -> now, Runnable::run);

    private AtwService.Line call(AtwService.Ear ear) throws Exception {
        calls++;
        if (offline) throw new java.io.IOException("offline");
        this.ear = ear;
        return new AtwService.Line() {
            @Override public void say(String words) { said.add(words); }

            @Override public void hangUp() { hungUp++; }
        };
    }

    private static Set<UUID> players(int count) {
        Set<UUID> all = new LinkedHashSet<>();
        while (all.size() < count) all.add(UUID.randomUUID());
        return all;
    }

    private void run(Set<UUID> around, int seconds) {
        for (int i = 0; i < seconds; i++) { service.step(around, "me", () -> new Account("", "")); now += 1000; }
    }

    private static List<String> asked(String words) {
        List<String> ids = new ArrayList<>();
        JsonArray who = new JsonParser().parse(words).getAsJsonObject().getAsJsonArray("who");
        for (JsonElement each : who) ids.add(each.getAsString());
        return ids;
    }

    /** Answers every open question as the service does. */
    private void answer() {
        String words = said.get(said.size() - 1);
        if (words.equals("ping")) { ear.hear("pong"); return; }
        JsonObject out = new JsonObject();
        JsonArray on = new JsonArray();
        for (UUID id : there) if (asked(words).contains(AtwService.plain(id))) on.add(new com.google.gson.JsonPrimitive(AtwService.plain(id)));
        out.add("on", on);
        ear.hear(out.toString());
    }

    @Test void eightyPlayersAreOneQuestionAndRemembered() {
        Set<UUID> around = players(80);
        UUID friend = around.iterator().next();
        there.add(friend);
        run(around, 1);
        ear.hear("{\"nonce\":\"n\"}");
        run(around, 5);
        assertEquals(1, said.size());
        assertEquals(80, asked(said.get(0)).size());
        answer();
        for (UUID id : around) assertEquals(id.equals(friend), service.answers.on(id, now));
        run(around, 110);
        assertEquals(1, said.size(), "a no is remembered as well");
        // After five minutes the noes are asked again, and the yes after ten.
        for (int i = 0; i < 250; i++) { run(around, 1); if (said.size() > 1 && !said.get(said.size() - 1).equals("ping") && said.size() > 2) break; if (said.get(said.size() - 1).equals("ping")) ear.hear("pong"); }
        assertEquals(79, asked(said.get(said.size() - 1)).size());
        assertTrue(service.answers.on(friend, now));
        assertEquals(1, calls);
    }

    @Test void manyNewPlayersAreAskedAboutNoFasterThanTheServiceAllows() {
        Set<UUID> around = players(1);
        run(around, 1);
        ear.hear("{\"nonce\":\"n\"}");
        int questions = 0;
        for (int i = 0; i < 3600; i++) {
            around.addAll(players(1));
            int before = said.size();
            run(around, 1);
            if (said.size() > before) { if (said.get(said.size() - 1).startsWith("{")) questions++; answer(); }
        }
        assertTrue(questions <= AtwService.BURST + 3600_000 / AtwService.REFILL, questions + " questions in an hour");
        assertTrue(questions > 30, questions + " questions in an hour");
        for (String each : said) if (each.startsWith("{")) assertTrue(asked(each).size() <= AtwService.MOST);
    }

    @Test void withoutAnAnswerItBacksOffAndStaysQuiet() {
        offline = true;
        Set<UUID> around = players(3);
        run(around, 3600);
        assertTrue(calls >= 4 && calls <= 9, calls + " calls in an hour");
        assertFalse(service.answers.on(around.iterator().next(), now));
        offline = false;
        int before = calls;
        for (int i = 0; i < 2700 && calls == before; i++) run(around, 1);
        ear.hear("{\"nonce\":\"n\"}");
        run(around, 4);
        assertTrue(said.get(said.size() - 1).startsWith("{\"who\""));
    }

    @Test void aServiceThatFallsSilentIsLeft() {
        Set<UUID> around = players(3);
        run(around, 1);
        ear.hear("{\"nonce\":\"n\"}");
        run(around, 30);
        assertEquals(1, hungUp);
        ear.hear("{\"on\":[]}");
        ear.gone();
        assertEquals(1, hungUp, "words from an old connection count for nothing");
    }

    @Test void itEndsAMinuteAfterTheServerAndWithTheAccount() {
        Set<UUID> around = players(3);
        run(around, 1);
        ear.hear("{\"nonce\":\"n\"}");
        run(around, 4);
        answer();
        run(Set.of(), 30);
        assertEquals(0, hungUp, "a change of lobby keeps the connection");
        run(Set.of(), 40);
        assertEquals(1, hungUp);
        run(Set.of(), 600);
        assertEquals(1, calls);
        run(around, 2);
        assertEquals(2, calls);
        service.step(around, "somebody else", () -> new Account("", ""));
        assertEquals(2, hungUp);
        assertEquals(3, calls);
    }

    @Test void nonsenseIsTakenAsAFault() {
        Set<UUID> around = players(1);
        run(around, 1);
        ear.hear("<html>");
        assertEquals(1, hungUp);
        run(around, 5);
        assertEquals(1, calls);
    }

    @Test void dawnIsAskedSlowlyAndNotAfterAFault() {
        List<UUID> asked = new ArrayList<>();
        boolean[] broken = {false};
        DawnPresence dawn = new DawnPresence(id -> { asked.add(id); return broken[0] ? CompletableFuture.failedFuture(new java.io.IOException()) : CompletableFuture.completedFuture(asked.size() == 1); }, () -> now, Runnable::run);
        Set<UUID> around = players(20);
        for (int i = 0; i < 60; i++) { dawn.step(around); now += 1000; }
        assertEquals(20, asked.size());
        assertEquals(20, new HashSet<>(asked).size());
        assertTrue(dawn.answers.on(asked.get(0), now));
        assertFalse(dawn.answers.on(asked.get(1), now));
        broken[0] = true;
        around = players(20);
        for (int i = 0; i < 3600; i++) { dawn.step(around); now += 1000; }
        assertTrue(asked.size() <= 27, asked.size() + " questions to a broken service in an hour");
    }
}
