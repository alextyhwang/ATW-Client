package com.atw.rebrand.skin;

import com.atw.modern.menu.AtwScreen;
import net.minecraft.client.gui.screens.Screen;

/** Asks before the game is left. */
final class QuitScreen extends AtwScreen {
    QuitScreen(Screen parent) {
        super("Quit ATW Client?", parent);
        QuitBox.reset();
    }

    /** The main menu is the last picture, which the launcher fades out. */
    private void quit() {
        close();
        Show.leave();
    }

    @Override protected boolean press(int button) { return Press.at(button); }

    @Override protected boolean key(int code) {
        if (code != 257 && code != 335) return false;
        quit();
        return true;
    }

    @Override protected void paint() {
        Paint.open();
        try {
            Backdrop.window();
            Page.begin(this);
            QuitBox.draw(() -> { Sounds.play("click"); quit(); }, () -> { Sounds.play("click"); close(); });
        } finally { Paint.close(); }
    }
}
