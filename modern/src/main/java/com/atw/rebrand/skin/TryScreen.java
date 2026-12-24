package com.atw.rebrand.skin;

import com.atw.modern.menu.AtwScreen;

/** Only the bar of {@link ShaderTry}: the world behind it goes on. */
final class TryScreen extends AtwScreen {
    TryScreen() { super("Try shaders", null); }

    @Override protected void paint() {
        Paint.open();
        try {
            Page.begin(this);
            ShaderTry.draw();
        } finally { Paint.close(); }
    }

    @Override protected boolean press(int button) { return Press.at(button); }

    @Override protected boolean key(int code) { return ShaderTry.key(code); }

    /** Escape. */
    @Override public void close() { ShaderTry.undo(); }

    @Override public boolean isPauseScreen() { return false; }
}
