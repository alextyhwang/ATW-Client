package com.atw.rebrand.skin;

import com.atw.modern.old.Mouse;

/** Clicks arrive between two frames, so the page has to hear where the pointer is now. */
final class Press {
    private Press() {}

    static boolean at(int button) {
        Page.mouseX = Mouse.x;
        Page.mouseY = Mouse.y;
        return Page.press(button);
    }
}
