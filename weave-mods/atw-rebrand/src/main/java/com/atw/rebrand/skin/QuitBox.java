package com.atw.rebrand.skin;

/** The question behind the Quit button, for both games. */
final class QuitBox {
    private static final float LEFT = 490, TOP = 310, WIDTH = 460, HEIGHT = 170, PAD = 30, BUTTON = (WIDTH - 2 * PAD - 16) / 2;
    private static final String WORDS = "Quit ATW Client?";
    private static final Object SHOWN = new Object(), QUIT = new Object(), STAY = new Object();

    private QuitBox() {}

    /** Page has begun, and the picture behind it is drawn. */
    static void draw(Runnable quit, Runnable stay) {
        Reveal.arriving(Surface.hover(SHOWN, true), 10, () -> {
            float s = Paint.s;
            Paint.begin();
            Paint.softShadow(Paint.x(LEFT), Paint.y(TOP + 22), WIDTH * s, HEIGHT * s, 70 * s, 0x6606071E);
            Paint.rect(Paint.x(LEFT), Paint.y(TOP + HEIGHT), WIDTH * s, 8 * s, 0xFF151519);
            Paint.rect(Paint.x(LEFT), Paint.y(TOP), WIDTH * s, HEIGHT * s, 0xFF252526);
            Paint.end();
            Page.text(WORDS, 720 - Page.width(WORDS, 24) / 2, TOP + 34, 24, Surface.TEXT);
            Page.button("Cancel", LEFT + PAD, TOP + 84, BUTTON, 52, Surface.Size.NORMAL, 24, false, STAY, button -> stay.run());
            Page.button("Quit", LEFT + PAD + BUTTON + 16, TOP + 84, BUTTON, 52, Surface.Size.NORMAL, 24, true, QUIT, button -> quit.run());
        });
    }

    /** Before the box comes up again. */
    static void reset() { Surface.forget(SHOWN); }
}
