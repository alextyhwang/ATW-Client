package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.rebrand.skin.TextLine.Move;
import org.junit.jupiter.api.Test;

class TextLineTest {
    /** Never the clipboard of the computer. */
    private static final class Clip implements TextLine.Clip {
        String kept = "";
        @Override public String get() { return kept; }
        @Override public void set(String text) { kept = text; }
    }

    private final Clip clip = new Clip();

    /** | is the caret, [ or ] the other end of the selection. */
    private static TextLine line(boolean mac, String shown) {
        TextLine line = new TextLine(mac);
        line.set(shown.replaceAll("[|\\[\\]]", ""));
        int caret = shown.replaceAll("[\\[\\]]", "").indexOf('|'), other = shown.replace("|", "").replace(']', '[').indexOf('[');
        line.press(other < 0 ? caret : other, 1, false);
        if (other >= 0) line.press(caret, 1, true);
        return line;
    }

    private static String shown(TextLine line) {
        StringBuilder text = new StringBuilder(line.text());
        int caret = line.caret(), other = line.other();
        if (caret == other) return text.insert(caret, '|').toString();
        return caret > other ? text.insert(caret, '|').insert(other, '[').toString() : text.insert(other, ']').insert(caret, '|').toString();
    }

    private static void moves(boolean mac, String from, int way, Move how, boolean selecting, String to) {
        TextLine line = line(mac, from);
        line.move(way, how, selecting);
        assertEquals(to, shown(line), from);
    }

    @Test void moves() {
        moves(true, "a|b", 1, Move.LETTER, false, "ab|");
        moves(true, "|ab", -1, Move.LETTER, false, "|ab");
        moves(true, "a[bc|d", -1, Move.LETTER, false, "a|bcd");
        moves(true, "a|bc]d", 1, Move.LETTER, false, "abc|d");
        moves(true, "a|bc", 1, Move.LETTER, true, "a[b|c");
        moves(true, "ab|cd", -1, Move.END, true, "|ab]cd");
        moves(true, "|fps limit", 1, Move.WORD, false, "fps| limit");
        moves(false, "|fps limit", 1, Move.WORD, false, "fps |limit");
        moves(true, "fps| limit", 1, Move.WORD, true, "fps[ limit|");
        moves(true, "fps limit |", -1, Move.WORD, false, "fps |limit ");
        moves(true, "x|\uD83D\uDE00y", 1, Move.LETTER, false, "x\uD83D\uDE00|y");
        moves(true, "e\u0301|x", -1, Move.LETTER, false, "|e\u0301x");
    }

    @Test void erases() {
        TextLine line = line(true, "fps limit now|");
        line.erase(-1, Move.WORD);
        assertEquals("fps limit |", shown(line));
        line.erase(-1, Move.LETTER);
        line.erase(-1, Move.END);
        assertEquals("|", shown(line));
        line.undo(); line.undo(); line.undo();
        assertEquals("fps limit now|", shown(line));
        line.redo();
        assertEquals("fps limit |", shown(line));
        TextLine words = line(false, "one |two three");
        words.erase(1, Move.WORD);
        assertEquals("one |three", shown(words));
        TextLine chosen = line(false, "o[ne tw|o");
        chosen.erase(1, Move.WORD);
        assertEquals("o|o", shown(chosen));
    }

    @Test void copiesAndPastes() {
        TextLine line = line(true, "search|");
        line.copy(clip, false);
        assertEquals("", clip.kept, "nothing chosen");
        line.all();
        assertEquals("[search|", shown(line));
        line.copy(clip, true);
        assertEquals("search", clip.kept);
        assertEquals("|", shown(line));
        clip.kept = "a\nb\u00a7c\uF702";
        line.paste(clip);
        assertEquals("a bc|", shown(line));
        line.undo();
        line.undo();
        assertEquals("[search|", shown(line));
    }

    @Test void passwordsStayHidden() {
        TextLine line = line(false, "two words|");
        line.hidden = true;
        line.all();
        line.copy(clip, true);
        assertEquals("", clip.kept);
        line.press(9, 1, false);
        line.move(-1, Move.WORD, false);
        assertEquals("|two words", shown(line), "a word would tell where the space is");
        line.press(1, 2, false);
        assertEquals("[two words|", shown(line));
    }

    @Test void undoTakesBackWhatWasTypedInOneGo() {
        TextLine line = new TextLine(true);
        long second = 1_000_000_000L;
        line.type("f", second);
        line.type("p", second + 100);
        line.type("s", second + 200);
        line.type("!", 3 * second);
        line.undo();
        assertEquals("fps|", shown(line));
        line.undo();
        assertEquals("|", shown(line));
        line.redo();
        line.type("x", 4 * second);
        line.redo();
        assertEquals("fpsx|", shown(line), "typing ends what could be done again");
    }

    @Test void mouse() {
        TextLine line = line(true, "|fps limit, now");
        line.press(6, 2, false);
        assertEquals("fps [limit|, now", shown(line));
        line.drag(13);
        assertEquals("fps [limit, now|", shown(line));
        line.drag(1);
        assertEquals("|fps limit], now", shown(line));
        line.press(6, 3, false);
        assertEquals("[fps limit, now|", shown(line));
        line.press(3, 1, false);
        line.drag(1);
        assertEquals("f|ps] limit, now", shown(line));
        line.press(8, 1, true);
        assertEquals("fps[ limi|t, now", shown(line));
        TextLine empty = new TextLine(true);
        empty.press(4, 2, false);
        assertEquals("|", shown(empty));
    }

    @Test void neverLongerThanAHundred() {
        TextLine line = new TextLine(true);
        line.set("x".repeat(99));
        clip.kept = "\uD83D\uDE00";
        line.paste(clip);
        assertEquals(99, line.text().length(), "half a sign is none");
        line.type("ab", 0);
        assertEquals(100, line.text().length());
    }
}
