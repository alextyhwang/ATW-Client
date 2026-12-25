package com.atw.rebrand.skin;

import java.util.ArrayList;
import java.util.List;

/** A question with two answers, for both games: the box in the middle of a page. */
final class AskBox {
    private static final float WIDTH = 356, HEIGHT = 140, LEFT = 720 - WIDTH / 2, TOP = 333, PAD = 24, BUTTON = (WIDTH - 2 * PAD - 12) / 2;
    private static final Object SHOWN = new Object(), YES = new Object(), NO = new Object();

    private AskBox() {}

    /** Page has begun, and the picture behind it is drawn. lines are quieter, below the title. */
    static void draw(String title, List<String> lines, String no, String yes, Runnable refuse, Runnable agree) {
        Reveal.arriving(Surface.hover(SHOWN, true), 10, () -> {
            List<String> head = wrap(title), more = new ArrayList<>();
            for (String line : lines) more.addAll(wrap(line));
            float step = Page.LINE, gap = more.isEmpty() ? 0 : 6, grown = (head.size() - 1 + more.size()) * step + gap, top = TOP - 2 * Math.round(grown / 4), height = HEIGHT + grown, s = Paint.s;
            Paint.begin();
            Paint.softShadow(Paint.x(LEFT), Paint.y(top + 22), WIDTH * s, height * s, 70 * s, 0x6606071E);
            Paint.rect(Paint.x(LEFT), Paint.y(top + height), WIDTH * s, 8 * s, 0xFF151519);
            Paint.rect(Paint.x(LEFT), Paint.y(top), WIDTH * s, height * s, 0xFF252526);
            Paint.end();
            float y = top + 28;
            for (String line : head) y = line(line, y, step, Surface.TEXT);
            y += gap;
            for (String line : more) y = line(line, y, step, Surface.QUIET);
            Page.button(no, LEFT + PAD, top + height - 76, BUTTON, MainMenu.HIGH, Surface.Size.NORMAL, Type.BUTTON, false, NO, button -> refuse.run());
            Page.button(yes, LEFT + PAD + BUTTON + 12, top + height - 76, BUTTON, MainMenu.HIGH, Surface.Size.NORMAL, Type.BUTTON, true, YES, button -> agree.run());
        });
    }

    private static float line(String text, float y, float step, int color) {
        Page.text(text, 720 - Page.wide(text, Type.ROW) / 2, y, Type.ROW, color);
        return y + step;
    }

    /** Also breaks one long word, such as an address: its end says whose it is and must not be cut off. */
    static List<String> wrap(String text) {
        float room = WIDTH - 2 * PAD;
        List<String> lines = new ArrayList<>();
        for (String line : Page.wrap(text, Type.ROW, room)) {
            while (Page.wide(line, Type.ROW) > room) {
                int end = line.length() - 1;
                while (end > 1 && Page.wide(line.substring(0, end), Type.ROW) > room) end--;
                lines.add(line.substring(0, end));
                line = line.substring(end);
            }
            lines.add(line);
        }
        return lines;
    }

    /** Before the box comes up again. */
    static void reset() { Surface.forget(SHOWN); }
}
