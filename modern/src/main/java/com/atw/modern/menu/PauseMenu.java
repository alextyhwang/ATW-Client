package com.atw.modern.menu;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import net.minecraft.client.gui.screens.Screen;

public final class PauseMenu extends AtwScreen {
    /** Minecraft's own menu, kept because leaving a world is its work. */
    private final Screen original;

    public PauseMenu(Screen original) {
        super("Game menu", null);
        this.original = original;
    }

    private void leave() {
        // Its buttons exist once it knows the size of the window. It is never shown.
        //#if MC >= 12111
        original.init(Canvas.width(), Canvas.height());
        //#else
        original.init(Mc.mc(), Canvas.width(), Canvas.height());
        //#endif
        if (!Menus.press(original, "menu.returnToMenu", "menu.disconnect")) Menus.showOriginal(original);
    }

    @Override
    protected void page(Canvas c) {
        boolean alone = Mc.mc().hasSingleplayerServer();
        // The stack is drawn at 90% of the design page, as on 1.8.9.
        Look.title(c, 720, 220, 427);
        button(c, "Back to Game", 507, 316, 427, 50, 22, true, this::close);
        button(c, "ATW Options", 507, 382, 427, 50, 22, false, () -> Mc.open(new ModsPage(this)));
        button(c, "Minecraft Options", 507, 447, 427, 50, 22, false, () -> Mc.open(MainMenu.options(this)));
        button(c, alone ? "Save and Quit to Title" : "Disconnect", 507, 513, 427, 50, 22, false, this::leave);
        button(c, "Packs", 1304, 28, 104, 40, 16, false, () -> Mc.open(new PacksPage(this)));
        Look.text(c, "ATW Client " + MainMenu.version(), 32, 757, 16, Look.TEXT);
    }
}
