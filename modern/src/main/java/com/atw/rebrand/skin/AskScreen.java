package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;
import com.atw.modern.menu.AtwScreen;
import net.minecraft.client.gui.screens.Screen;

/** One of Lunar's questions in our window. It can come up while somebody plays, so a click already under way does not count, and Enter agrees to nothing. */
public final class AskScreen extends AtwScreen {
    private static final long UNDER_WAY = 500_000_000L;
    private final Question question;
    private final long since = System.nanoTime();
    private boolean answered;

    private AskScreen(Question question, Screen parent) {
        super(question.title(), parent);
        this.question = question;
        AskBox.reset();
    }

    /** Ours for what Lunar is about to show, or null when that is no question. */
    public static Screen of(Object asked, Screen parent) {
        Question question = Question.of(asked);
        return question == null ? null : new AskScreen(question, parent);
    }

    private void answer(boolean yes) {
        if (answered) return;
        answered = true;
        question.answer().accept(yes);
        // Lunar goes on to another screen itself, or back.
        if (Mc.screen() == this) super.close();
    }

    @Override public void close() { answer(false); }

    @Override protected boolean press(int button) { return System.nanoTime() - since > UNDER_WAY && Press.at(button); }

    @Override public boolean isPauseScreen() { return false; }

    @Override protected void paint() {
        Paint.open();
        try {
            Backdrop.window();
            Page.begin(this);
            AskBox.draw(question.title(), question.lines(), question.no(), question.yes(), () -> { Sounds.play("click"); answer(false); }, () -> { Sounds.play("click"); answer(true); });
        } finally { Paint.close(); }
    }
}
