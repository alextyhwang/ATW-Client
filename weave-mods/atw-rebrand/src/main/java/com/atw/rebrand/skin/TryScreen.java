package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/** Only the bar of {@link ShaderTry}: the world behind it goes on. */
public final class TryScreen extends GuiScreen {
    private static void guarded(Runnable work) {
        try { work.run(); }
        catch (RuntimeException | LinkageError error) {
            ATWRebrand.log("Trying a look failed: " + error);
            Minecraft.getMinecraft().displayGuiScreen(null);
        }
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partial) {
        guarded(() -> {
            Paint.open();
            try {
                Page.begin(Minecraft.getMinecraft());
                ShaderTry.draw();
            } finally { Paint.close(); }
        });
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) { guarded(() -> Page.press(button)); }

    @Override protected void keyTyped(char typed, int code) { guarded(() -> { if (code == Keyboard.KEY_ESCAPE) ShaderTry.undo(); else ShaderTry.key(code); }); }

    @Override public boolean doesGuiPauseGame() { return false; }
}
