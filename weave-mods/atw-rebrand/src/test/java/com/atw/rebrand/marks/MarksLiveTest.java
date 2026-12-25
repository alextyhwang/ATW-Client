package com.atw.rebrand.marks;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.rebrand.look.Account;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/** Optional: the real connection. Start "node services/marks/test.mjs --stay A B C" and set ATW_MARKS_STAY to "A B C": A is this player, the others are on ATW. */
class MarksLiveTest {
    @Test void aPlayerIsSeenAndSeesTheOthers() throws Exception {
        String stay = System.getenv("ATW_MARKS_STAY");
        Assumptions.assumeTrue(stay != null && !stay.isEmpty(), "ATW_MARKS_STAY not set");
        Path address = Files.createTempFile("marks", ".txt");
        Files.writeString(address, "ws://127.0.0.1:8797/v1\n");
        System.setProperty("atw.marks", address.toString());
        System.setProperty("atw.look.test", "http://127.0.0.1:8798");
        List<UUID> ids = new ArrayList<>();
        for (String each : stay.split(" ")) ids.add(UUID.fromString(each.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5")));
        UUID self = ids.get(0), lunar = UUID.randomUUID(), nobody = UUID.randomUUID(), figure = UUID.nameUUIDFromBytes(new byte[1]);
        Set<UUID> around = new HashSet<>(ids);
        around.addAll(List.of(lunar, nobody, figure));
        // On both: ATW wins.
        Marks.lunar = id -> id.equals(lunar) || id.equals(ids.get(1)) || id.equals(figure);
        for (int i = 0; i < 12 && Marks.of(ids.get(1)) != Mark.ATW; i++) { Marks.tick(around, self, () -> new Account(self.toString(), "")); Thread.sleep(1000); }
        for (UUID id : ids) assertEquals(Mark.ATW, Marks.of(id));
        assertEquals(Mark.LUNAR, Marks.of(lunar));
        assertNull(Marks.of(nobody));
        assertNull(Marks.of(figure));
        // Seen by a stranger with a connection of their own.
        List<String> heard = Collections.synchronizedList(new ArrayList<>());
        java.net.http.WebSocket guest = java.net.http.HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(java.net.URI.create("ws://127.0.0.1:8797/v1"), new java.net.http.WebSocket.Listener() {
            @Override public java.util.concurrent.CompletionStage<?> onText(java.net.http.WebSocket from, CharSequence words, boolean last) { heard.add(words.toString()); from.request(1); return null; }
        }).join();
        guest.sendText("{\"who\":[\"" + AtwService.plain(self) + "\"]}", true).join();
        Thread.sleep(700);
        assertTrue(heard.contains("{\"on\":[\"" + AtwService.plain(self) + "\"]}"), heard.toString());
        Marks.tick(Set.of(), null, () -> new Account("", ""));
        assertFalse(Marks.any());
    }
}
