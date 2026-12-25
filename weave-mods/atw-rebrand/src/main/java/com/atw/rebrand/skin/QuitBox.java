package com.atw.rebrand.skin;

import java.util.List;

/** The question behind the Quit button, for both games. */
final class QuitBox {
    private QuitBox() {}

    /** Page has begun, and the picture behind it is drawn. */
    static void draw(Runnable quit, Runnable stay) { AskBox.draw("Quit ATW Client?", List.of(), "Cancel", "Quit", stay, quit); }

    /** Before the box comes up again. */
    static void reset() { AskBox.reset(); }
}
