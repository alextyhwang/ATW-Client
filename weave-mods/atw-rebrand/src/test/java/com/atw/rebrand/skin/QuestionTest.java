package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class QuestionTest {
    public interface Words { default String get(String part, Object... values) { return part.equals("lineTwo") ? "gui.some.lineTwo" : part.equals("warning") ? "WARNING!" : "Leave \u00A7l" + values[0] + "\u00A7r on Lunar Client?"; } }

    /** As Lunar's window: scrambled names, buttons and a color beside what counts. */
    public static class Window implements Words {
        private final Object button = new Object();
        private final Consumer<Boolean> told;
        private Supplier<String[]> own;
        private String path;
        private Object[] a = {}, b = {"the game"}, c = {};
        private boolean over;

        public Window(String path, Supplier<String[]> own, Consumer<Boolean> told) { this.path = path; this.own = own; this.told = told; }
    }

    public static final class Leaving extends Window { public Leaving(Consumer<Boolean> told) { super("gui.some", null, told); } }

    public static final class TransferRequest { public String getServerIp() { return "play.example.net "; } }

    @Test void lunarsWordsWithoutItsNameAndSigns() {
        List<Object> answers = new ArrayList<>();
        Question asked = Question.of(new Leaving(answers::add));
        assertEquals("Leave the game on the client?".replace("the client", Offered.plain("Lunar Client").toLowerCase()), asked.title());
        assertEquals(List.of(), asked.lines());
        asked.answer().accept(true);
        assertEquals(List.of(true), answers);
    }

    @Test void aServerThatSendsThePlayerOn() {
        TransferRequest request = new TransferRequest();
        Question asked = Question.of(new Window(null, () -> new String[] {"Transfer Request", "long", "words"}, yes -> request.getServerIp()));
        assertEquals("play.example.net", asked.title());
        assertEquals(List.of("Another server wants you to join"), asked.lines());
        assertEquals("Stay Join", asked.no() + " " + asked.yes());
    }

    @Test void itsOwnLines() {
        Question asked = Question.of(new Window(null, () -> new String[] {"Two maps", "Use ours?", ""}, yes -> { }));
        assertEquals("Two maps", asked.title());
        assertEquals(List.of("Use ours?"), asked.lines());
    }

    @Test void nothingElseIsAQuestion() {
        assertNull(Question.of(null));
        assertNull(Question.of("text"));
        assertNull(Question.of(new Object() { private Consumer<Boolean> one; private Supplier<String[]> two; private String three; }));
    }
}
