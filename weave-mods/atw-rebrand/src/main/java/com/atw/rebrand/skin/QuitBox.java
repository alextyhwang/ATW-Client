package com.atw.rebrand.skin;

/** The question behind the Quit button, for both games. */
final class QuitBox {
    private static final float WIDTH = 356, HEIGHT = 140, LEFT = 720 - WIDTH / 2, TOP = 333, PAD = 24, BUTTON = (WIDTH - 2 * PAD - 12) / 2;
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
            Page.text(WORDS, 720 - Page.width(WORDS, Type.ROW) / 2, TOP + 28, Type.ROW, Surface.TEXT);
            Page.button("Cancel", LEFT + PAD, TOP + 64, BUTTON, MainMenu.HIGH, Surface.Size.NORMAL, Type.BUTTON, false, STAY, button -> stay.run());
            Page.button("Quit", LEFT + PAD + BUTTON + 12, TOP + 64, BUTTON, MainMenu.HIGH, Surface.Size.NORMAL, Type.BUTTON, true, QUIT, button -> quit.run());
        });
    }

    /** Before the box comes up again. */
    static void reset() { Surface.forget(SHOWN); }
}
