package com.atw.modern.old;

/** A screen of the game, for the few shared lines that hand one on. */
public class GuiScreen {
    final Runnable open;

    GuiScreen(Runnable open) {
        this.open = open;
    }
}
