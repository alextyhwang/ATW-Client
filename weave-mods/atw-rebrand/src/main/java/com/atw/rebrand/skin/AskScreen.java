package com.atw.rebrand.skin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/** One of Lunar's questions in our window. It can come up while somebody plays, so a click already under way does not count, and Enter agrees to nothing. */
final class AskScreen extends GuiScreen {
    private static final long UNDER_WAY = 500_000_000L;
    private final GuiScreen parent;
    private final Question question;
    private final long since = System.nanoTime();
    private boolean answered;

    AskScreen(GuiScreen parent, Question question) {
        this.parent = parent;
        this.question = question;
        AskBox.reset();
    }

    private void answer(boolean yes) {
        if (answered) return;
        answered = true;
        question.answer().accept(yes);
        // Lunar goes on to another screen itself, or back.
        if (mc.currentScreen == this) mc.displayGuiScreen(parent);
    }

    @Override protected void keyTyped(char typed, int key) { if (key == Keyboard.KEY_ESCAPE) answer(false); }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) { if (System.nanoTime() - since > UNDER_WAY) Page.press(button); }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        Paint.open();
        try {
            Backdrop.window();
            Page.begin(Minecraft.getMinecraft());
            AskBox.draw(question.title(), question.lines(), question.no(), question.yes(), () -> { Sounds.play("click"); answer(false); }, () -> { Sounds.play("click"); answer(true); });
        } finally { Paint.close(); }
    }
}
