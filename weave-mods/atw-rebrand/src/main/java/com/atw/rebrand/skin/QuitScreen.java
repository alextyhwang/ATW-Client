package com.atw.rebrand.skin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/** Asks before the game is left. */
final class QuitScreen extends GuiScreen {
    private final GuiScreen parent;

    QuitScreen(GuiScreen parent) {
        this.parent = parent;
        QuitBox.reset();
    }

    private void stay() { mc.displayGuiScreen(parent); }

    /** The main menu is the last picture, which the launcher fades out. */
    private void quit() {
        stay();
        if (Show.present()) Reveal.quit();
        else mc.shutdown();
    }

    @Override protected void keyTyped(char typed, int key) {
        if (key == Keyboard.KEY_ESCAPE) stay();
        else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) quit();
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) { Page.press(button); }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        Paint.open();
        try {
            Backdrop.window();
            Page.begin(Minecraft.getMinecraft());
            QuitBox.draw(() -> { Sounds.play("click"); quit(); }, () -> { Sounds.play("click"); stay(); });
        } finally { Paint.close(); }
    }
}
