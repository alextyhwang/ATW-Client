package com.atw.rebrand.skin;

import java.text.BreakIterator;
import java.util.ArrayDeque;

/** One line of text being edited: caret, selection, undo. Knows nothing of keys, windows or the game. */
final class TextLine {
    enum Move { LETTER, WORD, END }

    interface Clip {
        String get();
        void set(String text);
    }

    private record State(String text, int caret, int other) {}

    private static final int MOST = 100, STEPS = 100;
    private static final long PAUSE = 1_000_000_000L;
    /** Windows and Linux go to the start of the next word, the Mac to the end of this one. */
    private final boolean mac;
    private final ArrayDeque<State> before = new ArrayDeque<>(), after = new ArrayDeque<>();
    private String text = "";
    /** The selection lies between the two; without one they are equal. The caret is the end that moves. */
    private int caret, other;
    private int wordFrom, wordTo;
    /** While typing goes on, one undo takes all of it back. */
    private boolean typing;
    private long typed;
    /** A password: its words are not shown, so nothing may tell where they are, and it is never copied. */
    boolean hidden;

    TextLine(boolean mac) { this.mac = mac; }

    String text() { return text; }
    int caret() { return caret; }
    int other() { return other; }
    boolean selected() { return caret != other; }

    /** From the page, not from the player: nothing to undo. */
    void set(String words) {
        text = words;
        caret = other = words.length();
        before.clear();
        after.clear();
        typing = false;
    }

    // ---- Moving ----

    void move(int way, Move how, boolean selecting) {
        typing = false;
        if (selected() && !selecting && how == Move.LETTER) caret = way < 0 ? Math.min(caret, other) : Math.max(caret, other);
        else caret = reach(way, how);
        if (!selecting) other = caret;
    }

    void all() {
        typing = false;
        other = 0;
        caret = text.length();
    }

    /** Lets go of the selection. */
    void drop() { typing = false; other = caret; }

    /** The mouse on the gap at index: once places the caret, twice takes the word, three times everything. */
    void press(int index, int times, boolean selecting) {
        typing = false;
        index = whole(index);
        if (times >= 3 || times == 2 && hidden) { wordFrom = 0; wordTo = text.length(); }
        else if (times == 2) { wordFrom = edge(index, -1); wordTo = edge(index, 1); }
        else {
            caret = index;
            if (!selecting) other = index;
            wordFrom = wordTo = other;
            return;
        }
        other = wordFrom;
        caret = wordTo;
    }

    /** The button is still held: after a double click the selection grows by words. */
    void drag(int index) {
        index = whole(index);
        if (wordFrom == wordTo) { caret = index; return; }
        if (index < wordFrom) { other = wordTo; caret = edge(index, -1); }
        else { other = wordFrom; caret = index > wordTo ? edge(index, 1) : wordTo; }
    }

    // ---- Changing ----

    void type(String words, long now) {
        words = clean(words);
        if (words.isEmpty()) return;
        boolean goesOn = typing && !selected() && now - typed < PAUSE;
        replace(Math.min(caret, other), Math.max(caret, other), words, !goesOn);
        typing = true;
        typed = now;
    }

    void erase(int way, Move how) {
        if (selected()) replace(Math.min(caret, other), Math.max(caret, other), "", true);
        else {
            // Backspace takes one accent or sign, Delete a whole letter with its accents.
            int to = way < 0 && how == Move.LETTER ? caret - (caret > 0 ? Character.charCount(text.codePointBefore(caret)) : 0) : reach(way, how);
            if (to != caret) replace(Math.min(caret, to), Math.max(caret, to), "", true);
        }
    }

    void copy(Clip clip, boolean cut) {
        if (!selected() || hidden) return;
        int from = Math.min(caret, other), to = Math.max(caret, other);
        clip.set(text.substring(from, to));
        if (cut) replace(from, to, "", true);
    }

    void paste(Clip clip) {
        String words = clean(clip.get());
        if (!words.isEmpty()) replace(Math.min(caret, other), Math.max(caret, other), words, true);
    }

    void undo() { swap(before, after); }

    void redo() { swap(after, before); }

    private void swap(ArrayDeque<State> from, ArrayDeque<State> to) {
        typing = false;
        if (from.isEmpty()) return;
        to.push(new State(text, caret, other));
        State state = from.pop();
        text = state.text;
        caret = state.caret;
        other = state.other;
    }

    private void replace(int from, int to, String words, boolean step) {
        int room = Math.max(0, MOST - text.length() + to - from);
        if (words.length() > room) words = words.substring(0, room > 0 && Character.isHighSurrogate(words.charAt(room - 1)) ? room - 1 : room);
        if (words.isEmpty() && from == to) return;
        if (step) {
            before.push(new State(text, caret, other));
            if (before.size() > STEPS) before.removeLast();
        }
        after.clear();
        typing = false;
        text = text.substring(0, from) + words + text.substring(to);
        caret = other = from + words.length();
    }

    /** No line breaks, no control signs, no color codes of the game, and none of the signs macOS gives to arrows and F keys. */
    static String clean(String words) {
        if (words == null) return "";
        StringBuilder kept = new StringBuilder();
        words.codePoints().forEach(c -> {
            if (c == '\t' || c == '\n') c = ' ';
            if (c >= ' ' && (c < 127 || c > 159) && c != 167 && (c < 0xF700 || c > 0xF8FF)) kept.appendCodePoint(c);
        });
        return kept.toString();
    }

    // ---- Places ----

    private int reach(int way, Move how) {
        if (how == Move.END || how == Move.WORD && hidden) return way < 0 ? 0 : text.length();
        if (how == Move.WORD) return word(way);
        BreakIterator letters = BreakIterator.getCharacterInstance();
        letters.setText(text);
        if (way < 0) return caret == 0 ? 0 : letters.preceding(caret);
        return caret >= text.length() ? text.length() : letters.following(caret);
    }

    private int word(int way) {
        int i = caret;
        if (way < 0) {
            while (i > 0 && kind(i - 1) == 0) i--;
            if (i > 0) for (int kind = kind(i - 1); i > 0 && kind(i - 1) == kind; ) i--;
        } else if (mac) {
            while (i < text.length() && kind(i) == 0) i++;
            if (i < text.length()) for (int kind = kind(i); i < text.length() && kind(i) == kind; ) i++;
        } else {
            if (i < text.length()) for (int kind = kind(i); i < text.length() && kind(i) == kind; ) i++;
            while (i < text.length() && kind(i) == 0) i++;
        }
        return i;
    }

    /** Where the run of letters, spaces or signs around a gap begins or ends. */
    private int edge(int index, int way) {
        if (text.isEmpty()) return 0;
        int kind = kind(Math.min(index, text.length() - 1)), i = index;
        if (index > 0 && kind != 1 && kind(index - 1) == 1) kind = 1;
        if (way < 0) while (i > 0 && kind(i - 1) == kind) i--;
        else while (i < text.length() && kind(i) == kind) i++;
        return i;
    }

    /** Space 0, part of a word 1, other signs 2. */
    private int kind(int index) {
        char c = text.charAt(index);
        return Character.isWhitespace(c) ? 0 : Character.isLetterOrDigit(c) || c == '_' || Character.isSurrogate(c) || Character.getType(c) == Character.NON_SPACING_MARK ? 1 : 2;
    }

    private int whole(int index) {
        index = Math.max(0, Math.min(text.length(), index));
        return index > 0 && index < text.length() && Character.isLowSurrogate(text.charAt(index)) ? index - 1 : index;
    }
}
